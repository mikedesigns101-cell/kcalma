"""Robot de las correcciones de la cámara de Kcalma.

Cuando un usuario corrige un alimento o sus gramos tras una foto o un dictado, su móvil deja un comentario en la
incidencia «Buzón de correcciones de la cámara (no cerrar)» (etiqueta «correcciones») con las correcciones en texto:
nunca la foto ni datos personales. Este robot, que lanza la GitHub Action con cada comentario nuevo, recoge TODOS los
comentarios pendientes, actualiza comunidad/correcciones/estado.json y borra los comentarios. Después publica
comunidad/correcciones.json, que bajan las apps.

Reglas:
  - Solo valen los comentarios del dueño del repositorio (con cuya clave publican las apps).
  - Cada móvil (id al azar de 8 hex) cuenta UN voto por búsqueda: el último. Reenviar lo mismo no suma.
  - Se publica una búsqueda solo si el alimento ganador lo han elegido al menos MIN_MOVILES móviles distintos
    y es mayoría estricta de los móviles que han corregido esa búsqueda.
  - El factor de gramos es la mediana de gramos finales / gramos de la IA de quienes eligieron el ganador,
    acotado a 0,6-1,6; se omite si queda casi en 1.
  - Se publica solo la identidad del alimento (nombre, código de barras), nunca datos nutricionales: la app lo busca
    en su propia base.

El texto de los comentarios es entrada no fiable: solo se lee como JSON, nunca se ejecuta.
"""
import datetime
import json
import os
import re
import statistics
import subprocess
import sys
import unicodedata

AQUI = os.path.dirname(os.path.abspath(__file__))
ESTADO = os.path.join(AQUI, "correcciones", "estado.json")
PUBLICO = os.path.join(AQUI, "correcciones.json")
MIN_MOVILES = 3
FACTOR_MIN, FACTOR_MAX = 0.6, 1.6
MAX_ITEMS_POR_ENVIO = 50
MAX_BUSQUEDAS = 3000
MAX_MOVILES_POR_BUSQUEDA = 500


def normalizar(texto):
    """Igual que normalizar() de la app: minúsculas, sin tildes, solo a-z y 0-9 separados por un espacio."""
    t = unicodedata.normalize("NFKD", texto.lower())
    t = "".join(c for c in t if unicodedata.category(c) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", t).strip()


def leer_cuerpo(cuerpo):
    m = re.search(r"```(?:json)?\s*(\{.*?\})\s*```", cuerpo or "", re.S)
    try:
        dato = json.loads(m.group(1) if m else cuerpo)
    except (ValueError, TypeError):
        return None
    return dato if isinstance(dato, dict) else None


def _num(v, minimo, maximo):
    return isinstance(v, (int, float)) and not isinstance(v, bool) and minimo <= v <= maximo


def item_valido(i):
    """Devuelve el voto limpio ({busqueda, nombre, codigo, generico, ratio}) o None si el item no vale."""
    if not isinstance(i, dict):
        return None
    b, f = i.get("b"), i.get("f")
    if not (isinstance(b, str) and isinstance(f, str) and isinstance(i.get("n"), str)):
        return None
    busqueda = normalizar(b)
    if not (1 <= len(busqueda) <= 60) or not (1 <= len(f.strip()) <= 80) or normalizar(f) == "":
        return None
    codigo = i.get("k")
    if codigo is not None and not (isinstance(codigo, str) and re.fullmatch(r"[0-9]{6,14}", codigo)):
        return None
    if not isinstance(i.get("e"), bool) or not _num(i.get("g"), 1, 2000) or not _num(i.get("x"), 1, 5000):
        return None
    ratio = min(max(i["x"] / i["g"], 0.2), 5.0)
    return {"busqueda": busqueda, "nombre": f.strip(), "codigo": codigo, "generico": i["e"], "ratio": round(ratio, 3)}


def clave_alimento(voto):
    return "c:" + voto["codigo"] if voto["codigo"] else "n:" + normalizar(voto["nombre"])


def procesar(comentarios, estado, hoy):
    """Aplica los comentarios (en orden) a [estado] (busqueda → móvil → voto). Devuelve cuántos items se han aceptado."""
    aceptados = 0
    for c in comentarios:
        if c.get("assoc") != "OWNER":
            continue
        d = leer_cuerpo(c.get("body"))
        if d is None or d.get("v") != 1 or not (isinstance(d.get("m"), str) and re.fullmatch(r"[0-9a-f]{8}", d["m"])):
            continue
        items = d.get("c")
        if not isinstance(items, list):
            continue
        for i in items[:MAX_ITEMS_POR_ENVIO]:
            voto = item_valido(i)
            if voto is None:
                continue
            b = voto.pop("busqueda")
            if b not in estado and len(estado) >= MAX_BUSQUEDAS:
                continue
            moviles = estado.setdefault(b, {})
            if d["m"] not in moviles and len(moviles) >= MAX_MOVILES_POR_BUSQUEDA:
                continue
            voto["t"] = hoy.isoformat()
            moviles[d["m"]] = voto
            aceptados += 1
    return aceptados


def publicar(estado):
    """Lista pública: solo las búsquedas con un ganador respaldado por MIN_MOVILES móviles y mayoría estricta."""
    salida = []
    for b in sorted(estado):
        votos = list(estado[b].values())
        grupos = {}
        for v in votos:
            grupos.setdefault(clave_alimento(v), []).append(v)
        clave, ganadores = max(grupos.items(), key=lambda kv: (len(kv[1]), kv[0]))
        n = len(ganadores)
        if n < MIN_MOVILES or n * 2 <= len(votos):
            continue
        ratio = statistics.median(v["ratio"] for v in ganadores)
        factor = min(max(ratio, FACTOR_MIN), FACTOR_MAX)
        primero = ganadores[0]
        salida.append({
            "b": b, "n": primero["nombre"], "c": primero["codigo"], "e": primero["generico"], "m": n,
            "f": None if abs(factor - 1) < 0.03 else round(factor, 2),
        })
    return salida


def cargar_estado():
    if os.path.exists(ESTADO):
        with open(ESTADO, encoding="utf-8") as f:
            return json.load(f)
    return {}


def guardar(ruta, dato):
    os.makedirs(os.path.dirname(ruta), exist_ok=True)
    with open(ruta, "w", encoding="utf-8", newline="\n") as f:
        json.dump(dato, f, ensure_ascii=False, indent=1, sort_keys=True)
        f.write("\n")


def main():
    numero = sys.argv[1]
    repo = os.environ["GH_REPO"]
    salida = subprocess.run(
        ["gh", "api", f"repos/{repo}/issues/{numero}/comments", "--paginate",
         "--jq", ".[] | {id, assoc: .author_association, body}"],
        capture_output=True, text=True, check=True, encoding="utf-8",
    ).stdout
    comentarios = [json.loads(linea) for linea in salida.splitlines() if linea.strip()]
    if not comentarios:
        return
    estado = cargar_estado()
    hoy = datetime.datetime.now(datetime.timezone.utc).date()
    aceptados = procesar(comentarios, estado, hoy)
    guardar(ESTADO, estado)
    guardar(PUBLICO, publicar(estado))
    # El buzón se vacía: lo válido ya está guardado y lo demás no sirve
    for c in comentarios:
        subprocess.run(["gh", "api", "-X", "DELETE", f"repos/{repo}/issues/comments/{c['id']}"], check=False)
    print(f"{len(comentarios)} comentarios, {aceptados} correcciones aceptadas")


if __name__ == "__main__":
    main()
