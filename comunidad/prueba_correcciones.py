"""Pruebas del robot de correcciones: python comunidad/prueba_correcciones.py"""
import datetime
import json

import correcciones as r

HOY = datetime.date(2026, 12, 1)


def item(**c):
    d = {"b": "Plátano", "n": "Plátano", "g": 100, "f": "Plátano de Canarias", "k": None, "e": True, "x": 130}
    d.update(c)
    return d


def com(items, movil="0a1b2c3d", assoc="OWNER", v=1):
    return {"id": 1, "assoc": assoc, "body": "```json\n" + json.dumps({"v": v, "m": movil, "c": items}) + "\n```"}


def moviles(cuantos, **c):
    return [com([item(**c)], movil="%08x" % (i + 1)) for i in range(cuantos)]


# Normalización igual que la de la app
assert r.normalizar("  Plátano, ¡MADURO! ") == "platano maduro"

# Válido: un solo móvil no llega al umbral, pero queda guardado
estado = {}
assert r.procesar([com([item()])], estado, HOY) == 1
assert list(estado) == ["platano"] and estado["platano"]["0a1b2c3d"]["ratio"] == 1.3
assert r.publicar(estado) == []

# Basura: se ignora sin romper nada
malos = [com([item()], assoc="NONE"), com([item()], v=2), com([item()], movil="XYZ"), com([item(g=0)]), com([item(x=99999)]),
         com([item(b="")]), com([item(f="   ")]), com([item(k="abc")]), com([item(e="si")]), com([item(b=5)]),
         {"id": 2, "assoc": "OWNER", "body": "hola"}, {"id": 3, "assoc": "OWNER", "body": "```json\n[1]\n```"},
         {"id": 4, "assoc": "OWNER", "body": None}, com("no es una lista"), com([1, "x", None])]
vacio = {}
assert r.procesar(malos, vacio, HOY) == 0 and vacio == {}

# Umbral de 3: con 2 móviles no se publica, con 3 sí
dos = {}
r.procesar(moviles(2), dos, HOY)
assert r.publicar(dos) == []
tres = {}
r.procesar(moviles(3), tres, HOY)
pub = r.publicar(tres)
assert len(pub) == 1 and pub[0]["b"] == "platano" and pub[0]["m"] == 3 and pub[0]["f"] == 1.3 and pub[0]["c"] is None and pub[0]["e"] is True

# El mismo móvil repetido no suma: cuenta un voto (el último)
repe = {}
r.procesar([com([item()]) for _ in range(10)], repe, HOY)
assert len(repe["platano"]) == 1 and r.publicar(repe) == []

# Mayoría: 3 contra 3 no es mayoría estricta; 4 contra 3 sí
dividido = {}
r.procesar(moviles(3) + [com([item(f="Banana", k="8410000000017", e=False)], movil="%08x" % (100 + i)) for i in range(3)], dividido, HOY)
assert r.publicar(dividido) == []
r.procesar([com([item()], movil="%08x" % 50)], dividido, HOY)
pub = r.publicar(dividido)
assert len(pub) == 1 and pub[0]["m"] == 4 and pub[0]["n"] == "Plátano de Canarias"

# Producto con código de barras, factor acotado (mediana 3,0 → 1,6) y casi 1 sin factor
caro = {}
r.procesar([com([item(f="Yogur", k="8410000000017", e=False, x=300)], movil="%08x" % (i + 1)) for i in range(3)], caro, HOY)
assert r.publicar(caro)[0]["c"] == "8410000000017" and r.publicar(caro)[0]["f"] == 1.6
igual = {}
r.procesar([com([item(x=101)], movil="%08x" % (i + 1)) for i in range(3)], igual, HOY)
assert r.publicar(igual)[0]["f"] is None

# Varios comentarios a la vez, con varias búsquedas y basura mezclada
varios = {}
lote = moviles(3) + moviles(3, b="Huevo", n="Huevo", f="Huevo cocido") + malos
assert r.procesar(lote, varios, HOY) == 6
assert [p["b"] for p in r.publicar(varios)] == ["huevo", "platano"]

# Nada que hacer: sin comentarios no cambia nada
assert r.procesar([], varios, HOY) == 0 and len(r.publicar(varios)) == 2
assert r.publicar({}) == []

# Topes de búsquedas
lleno = {"b%d" % i: {} for i in range(r.MAX_BUSQUEDAS)}
assert r.procesar([com([item(b="nueva")])], lleno, HOY) == 0

print("ok: todas las pruebas del robot de correcciones pasan")
