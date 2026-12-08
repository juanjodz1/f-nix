# Revisa los límites de Google Play y que la ficha no nombre marcas ajenas. Uso: python3 tienda/revisar_ficha.py
import re, sys, pathlib
texto = pathlib.Path(__file__).with_name("ficha.md").read_text(encoding="utf-8")
campos = dict(re.findall(r"^## (.+?)\n(.*?)(?=^## |\Z)", texto, flags=re.S | re.M))
limites = {"Título": 30, "Descripción breve": 80, "Descripción completa": 4000}
fallos = 0
for campo, limite in limites.items():
    n = len(campos[campo].strip())
    ok = n <= limite; fallos += not ok
    print(f"{'ok ' if ok else 'MAL'} {campo}: {n}/{limite}")
prohibidas = re.findall(r"jarvis|iron ?man|friday|marvel|disney|stark", texto, flags=re.I)
print(f"{'ok ' if not prohibidas else 'MAL'} marcas ajenas: {prohibidas}")
sys.exit(1 if fallos or prohibidas else 0)
