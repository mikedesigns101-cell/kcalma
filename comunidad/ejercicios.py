"""Robot de los ejercicios de la comunidad de Kcalma.

Lo lanza la GitHub Action con cada incidencia nueva que lleve la etiqueta «ejercicio» (un ejercicio que un usuario
ha creado en su móvil y quiere compartir) o «ejercicio-mal» (un usuario avisa de que uno está mal).

Frenos, por orden:
  1. Solo se aceptan incidencias con esas etiquetas, que solo puede poner quien tiene permisos en el repositorio.
  2. El ejercicio tiene que pasar la validación (las mismas reglas que la app: dominio/EjerciciosPropios.kt).
  3. Un nombre que ya existe (sin tildes ni mayúsculas ni signos) no se repite: se queda el que llegó primero.
     Contra el catálogo de la app no se puede comprobar: solo contra ejercicios.json.
  4. Como mucho MAX_DIA altas y MAX_DIA retiradas al día; el resto espera a que Mikel las revise.
  5. Una denuncia retira el ejercicio para todos hasta que se revise.

El texto de la incidencia es entrada no fiable: solo se lee como JSON, nunca se ejecuta.
"""
import datetime
import json
import os
import re
import sys

import robot  # comparte las funciones de lectura y de limpieza de texto

AQUI = os.path.dirname(os.path.abspath(__file__))
EJERCICIOS = os.path.join(AQUI, "ejercicios.json")
RETIRADOS = os.path.join(AQUI, "ejercicios_retirados.json")
MAX_DIA = 20
MAX_TOTAL = 3000
NOMBRE_MIN, NOMBRE_MAX = 3, 60
MAX_MUSCULOS, MAX_PASOS, MAX_LINEA = 6, 3, 140
MATERIALES = {"BARRA", "MANCUERNAS", "MAQUINA", "POLEA", "KETTLEBELL", "CUERPO"}
MUSCULOS = {"PECHO", "HOMBRO", "BICEPS", "TRICEPS", "ANTEBRAZO", "ABDOMEN", "OBLICUOS", "CUADRICEPS", "ADUCTORES", "GEMELOS",
            "TRAPECIO", "DORSAL", "LUMBAR", "GLUTEO", "ISQUIOS"}
# Los de fuerza y cardio; los de movilidad (GATO, SENTADO…) no se pueden elegir
PATRONES = {"SWING", "BISAGRA", "SENTADILLA", "GOBLET", "ZANCADA", "PRESS_BANCA", "PRESS_VERTICAL", "REMO", "DOMINADA", "JALON",
            "CURL", "TRICEPS", "FLEXION", "PLANCHA", "CRUNCH", "PUENTE", "GEMELO", "CURL_PIERNA", "CLEAN", "SNATCH", "THRUSTER",
            "ELEVACION", "FONDOS", "EXTENSION_PIERNA", "ESCALADOR", "SALTO", "TIJERA", "PASO_TIJERA", "RODILLAS", "MARCHA",
            "PATADA_GLUTEO", "BOXEO", "LATERAL", "HALO"}
# Palabras enteras: así «computadora» no tropieza con «puta»
PALABRAS_PROHIBIDAS = {"puta", "puto", "putas", "putos", "mierda", "gilipollas", "cabron", "polla", "pollas", "coño", "joder",
                       "maricon", "subnormal", "nazi", "hitler", "follar"}


def normalizar(nombre):
    return re.sub(r"[^a-z0-9]", "", robot.sin_tildes(nombre))


def texto_valido(s, minimo, maximo):
    if not isinstance(s, str):
        return False
    s = s.strip()
    if not (minimo <= len(s) <= maximo) or any(ord(c) < 32 for c in s) or "<" in s or ">" in s:
        return False
    plano = robot.sin_tildes(s)
    if "http" in plano or "www." in plano:
        return False
    return not (set(re.findall(r"[a-zñ]+", plano)) & PALABRAS_PROHIBIDAS)


def musculos(valor):
    if not isinstance(valor, list) or len(valor) > MAX_MUSCULOS or any(not isinstance(m, str) or m not in MUSCULOS for m in valor):
        return None
    return list(dict.fromkeys(valor))


def validar(a):
    """Devuelve (ejercicio limpio, None) o (None, motivo del rechazo). Aún sin id."""
    if not isinstance(a, dict):
        return None, "no es un objeto"
    nombre = a.get("nombre")
    if not texto_valido(nombre, NOMBRE_MIN, NOMBRE_MAX) or not re.search(r"[a-zA-ZáéíóúñÁÉÍÓÚÑ]{2}", nombre):
        return None, "el nombre no vale"
    if a.get("material") not in MATERIALES:
        return None, "el material no vale"
    if a.get("patron") not in PATRONES:
        return None, "el tipo de movimiento no vale"
    prin = musculos(a.get("principales"))
    sec = musculos(a.get("secundarios", []))
    if not prin:
        return None, "falta un músculo principal"
    if sec is None:
        return None, "los músculos secundarios no valen"
    pasos = a.get("pasos", [])
    if not isinstance(pasos, list) or len(pasos) > MAX_PASOS or any(not texto_valido(p, 1, MAX_LINEA) for p in pasos):
        return None, "los pasos no valen"
    error = a.get("error", "")
    if error not in (None, "") and not texto_valido(error, 1, MAX_LINEA):
        return None, "el error típico no vale"
    for k in ("por_lado", "por_tiempo"):
        if not isinstance(a.get(k, False), bool):
            return None, f"{k} no es verdadero o falso"
    return {
        "nombre": nombre.strip(), "material": a["material"], "patron": a["patron"],
        "principales": prin, "secundarios": [m for m in sec if m not in prin],
        "pasos": [p.strip() for p in pasos], "error": (error or "").strip(),
        "por_lado": a.get("por_lado", False), "por_tiempo": a.get("por_tiempo", False),
    }, None


def siguiente_numero(ejercicios, retirados):
    """El número siguiente de «c_<n>»; nunca repite uno ya usado (ni retirado)."""
    usados = [int(x["id"][2:]) for x in ejercicios + retirados if re.fullmatch(r"c_\d+", str(x.get("id", "")))]
    return max(usados, default=0) + 1


def procesar(etiquetas, cuerpo, numero_incidencia, hoy, ejercicios, retirados):
    """Decide qué hacer. Devuelve (acción, comentario): acción es 'publicado', 'retirado', 'duplicado' o 'esperar'."""
    datos = robot.json_del_cuerpo(cuerpo)
    if "ejercicio-mal" in etiquetas:
        id_ = datos.get("id") if isinstance(datos, dict) else None
        i = next((k for k, x in enumerate(ejercicios) if x.get("id") == id_), None)
        if i is None:
            return "duplicado", "Ese ejercicio no está (o ya no está) en la lista de la comunidad."
        if sum(1 for x in retirados if x.get("retirado") == hoy) >= MAX_DIA:
            return "esperar", f"Hoy ya se han retirado {MAX_DIA} ejercicios. Este aviso espera a que se revise a mano."
        quitado = ejercicios.pop(i)
        quitado.update(retirado=hoy, aviso=numero_incidencia)
        retirados.append(quitado)
        return "retirado", f"Retirado «{quitado['nombre']}» ({id_}) de la lista de la comunidad hasta que se revise."
    limpio, motivo = validar(datos)
    if limpio is None:
        return "esperar", f"No se publica solo: {motivo}. Queda a la espera de revisión."
    clave = normalizar(limpio["nombre"])
    if any(normalizar(x.get("nombre", "")) == clave for x in ejercicios):
        return "duplicado", "Ya hay un ejercicio con ese nombre en la lista de la comunidad; se queda el que llegó primero."
    if any(normalizar(x.get("nombre", "")) == clave for x in retirados):
        return "esperar", "Un ejercicio con ese nombre se retiró por un aviso. No vuelve a entrar sin revisión."
    if sum(1 for x in ejercicios if x.get("fecha") == hoy) >= MAX_DIA or len(ejercicios) >= MAX_TOTAL:
        return "esperar", f"Hoy ya han entrado {MAX_DIA} ejercicios nuevos. Este espera a que se revise a mano."
    limpio = {"id": f"c_{siguiente_numero(ejercicios, retirados)}", **limpio, "fecha": hoy, "incidencia": numero_incidencia}
    ejercicios.append(limpio)
    return "publicado", f"Publicado «{limpio['nombre']}» ({limpio['id']}). Llegará a las apps en un día como mucho."


def main():
    with open(sys.argv[1], encoding="utf-8") as f:
        incidencia = json.load(f)["issue"]
    etiquetas = [e["name"] for e in incidencia.get("labels", [])]
    if "ejercicio" not in etiquetas and "ejercicio-mal" not in etiquetas:
        return
    n = incidencia["number"]
    hoy = datetime.datetime.now(datetime.timezone.utc).date().isoformat()
    ejercicios, retirados = robot.leer(EJERCICIOS), robot.leer(RETIRADOS)
    accion, comentario = procesar(etiquetas, incidencia.get("body"), n, hoy, ejercicios, retirados)
    print(accion, "-", comentario)
    if accion in ("publicado", "retirado"):
        robot.escribir(EJERCICIOS, ejercicios)
        robot.escribir(RETIRADOS, retirados)
    # Lo publicado y lo repetido se cierra; lo retirado y lo que espera queda abierto para revisarlo
    if accion in ("publicado", "duplicado"):
        robot.gh("issue", "close", str(n), "--comment", comentario)
    else:
        robot.gh("issue", "comment", str(n), "--body", comentario)
        robot.gh("issue", "edit", str(n), "--add-label", "revisar")


if __name__ == "__main__":
    main()
