"""Pruebas del robot de ejercicios: python comunidad/prueba_ejercicios.py"""
import json

import ejercicios as robot

HOY = "2026-12-17"
BUENO = {"nombre": "Remo con toalla", "material": "CUERPO", "patron": "REMO", "principales": ["DORSAL"],
         "secundarios": ["BICEPS", "DORSAL"], "pasos": ["Agarra la toalla en una puerta", "Inclínate atrás y tira"],
         "error": "Encoger los hombros.", "por_lado": False, "por_tiempo": False}


def cuerpo(a):
    return "```json\n" + json.dumps(a, ensure_ascii=False) + "\n```"


def caso(etiqueta, a, lista=None, retirados=None):
    lista = [] if lista is None else lista
    retirados = [] if retirados is None else retirados
    return robot.procesar([etiqueta], cuerpo(a) if isinstance(a, dict) else a, 7, HOY, lista, retirados), lista, retirados


(accion, _), lista, _ = caso("ejercicio", BUENO)
assert accion == "publicado" and lista[0]["id"] == "c_1" and lista[0]["fecha"] == HOY and lista[0]["incidencia"] == 7, accion
assert lista[0]["secundarios"] == ["BICEPS"], "un músculo principal no se repite como secundario"

# Mínimos: sin pasos ni error ni secundarios
(accion, _), lista, _ = caso("ejercicio", {k: BUENO[k] for k in ("nombre", "material", "patron", "principales")})
assert accion == "publicado" and lista[0]["pasos"] == [] and lista[0]["por_lado"] is False

# Lo que no vale se queda esperando, sin publicar
for malo in [dict(BUENO, nombre="ab"), dict(BUENO, nombre="x" * 61), dict(BUENO, nombre="Mira http://x.es"),
             dict(BUENO, nombre="Ejercicio de mierda"), dict(BUENO, nombre="<script>"), dict(BUENO, nombre="123"),
             dict(BUENO, material="TELEFONO"), dict(BUENO, patron="GATO"), dict(BUENO, patron="NOEXISTE"),
             dict(BUENO, principales=[]), dict(BUENO, principales=["CEREBRO"]), dict(BUENO, principales="DORSAL"),
             dict(BUENO, secundarios=["PECHO"] * 7), dict(BUENO, pasos=["a"] * 4), dict(BUENO, pasos=["x" * 141]),
             dict(BUENO, pasos=["ve a www.malo.es"]), dict(BUENO, error="x" * 141), dict(BUENO, por_lado="si"),
             dict(BUENO, nombre=5)]:
    (accion, motivo), lista, _ = caso("ejercicio", malo)
    assert accion == "esperar" and lista == [], (malo, accion, motivo)

# «computadora» no es un insulto aunque contenga «puta»
(accion, _), _, _ = caso("ejercicio", dict(BUENO, nombre="Remo sin computadora"))
assert accion == "publicado"

# Texto que no es JSON, o JSON que no es un objeto: no se publica y no revienta
for raro in ["hola", "```json\n[1,2]\n```", "", None, "```json\n{\"nombre\": __import__('os')}\n```"]:
    (accion, _), lista, _ = caso("ejercicio", raro)
    assert accion == "esperar" and lista == [], raro

# Duplicado por nombre normalizado: sin tildes, mayúsculas ni signos
previo = [dict(BUENO, id="c_4", fecha="2026-12-01", nombre="Remo  con TOALLA!")]
(accion, _), lista, _ = caso("ejercicio", BUENO, previo)
assert accion == "duplicado" and len(lista) == 1
assert robot.normalizar("Sentadilla búlgara") == robot.normalizar("sentadilla  bulgara")

# Ids que no se repiten, ni con retirados
(accion, _), lista, _ = caso("ejercicio", dict(BUENO, nombre="Otro remo"), list(previo), [{"id": "c_9", "nombre": "Viejo"}])
assert accion == "publicado" and lista[-1]["id"] == "c_10", lista[-1]["id"]

# Tope diario
llenos = [dict(BUENO, id=f"c_{i}", nombre=f"Ejercicio {chr(97 + i)}", fecha=HOY) for i in range(robot.MAX_DIA)]
(accion, _), lista, _ = caso("ejercicio", BUENO, llenos)
assert accion == "esperar" and len(lista) == robot.MAX_DIA

# Una denuncia lo retira y no deja que vuelva a entrar solo
(accion, _), lista, fuera = caso("ejercicio-mal", {"id": "c_4", "motivo": "no es un ejercicio"}, previo)
assert accion == "retirado" and lista == [] and fuera[0]["retirado"] == HOY
(accion, _), lista, _ = caso("ejercicio", BUENO, [], fuera)
assert accion == "esperar" and lista == []
(accion, _), _, _ = caso("ejercicio-mal", {"id": "c_99"}, [])
assert accion == "duplicado"

print("ok: todas las pruebas del robot de ejercicios pasan")
