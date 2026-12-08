# Prueba en el PC de la gramática de «Fénix, despierta» con voz sintética (espeak-ng).
# Uso (fish):  python3 -m venv /tmp/v; /tmp/v/bin/pip install vosk
#              /tmp/v/bin/python pruebas-pc/vosk/probar_gramatica.py <carpeta vosk-model-small-es-0.42>
# Necesita espeak-ng y sox:  sudo pacman -S espeak-ng sox
# Sale con código 1 si alguna frase no da lo esperado.
import sys, json, wave, subprocess, tempfile, os, vosk
vosk.SetLogLevel(-1)
m = vosk.Model(sys.argv[1])
# Misma gramática que GRAMATICA en app/src/main/java/com/fenixasistente/app/activacion/DetectorFrase.kt.
# ensure_ascii=False: si «é» se escribe como la secuencia de escape \u00e9, Vosk no encuentra la palabra en su vocabulario.
G = json.dumps(["fénix despierta", "fénix", "despierta", "despierto", "felipe", "fenicio", "oye", "hoy", "[unk]"], ensure_ascii=False)
FRASE, UMBRAL = ["fénix", "despierta"], 0.9   # Sensibilidad MEDIA
esperado = {
    "fénix despierta": True, "fénix, despierta, qué hora es": True,
    "oye fénix": False, "despierta que es tarde": False, "el fénix renace": False, "félix ya despertó": False,
}

def activa(palabras):
    return any(all(palabras[i + j][0] == FRASE[j] and palabras[i + j][1] >= UMBRAL for j in range(len(FRASE)))
               for i in range(len(palabras) - len(FRASE) + 1))

fallos = 0
with tempfile.TemporaryDirectory() as d:
    wav, wav16 = os.path.join(d, "t.wav"), os.path.join(d, "t16.wav")
    for voz in ["es", "es-419"]:
        for f, quiero in esperado.items():
            subprocess.run(["espeak-ng", "-v", voz, "-s", "150", "-w", wav, f], check=True)
            subprocess.run(["sox", wav, "-r", "16000", "-c", "1", "-b", "16", wav16], check=True, capture_output=True)
            w = wave.open(wav16); r = vosk.KaldiRecognizer(m, 16000, G); r.SetWords(True)
            r.AcceptWaveform(w.readframes(w.getnframes()) + b"\0" * 16000)
            palabras = [(x["word"], x["conf"]) for x in json.loads(r.FinalResult()).get("result", [])]
            sale = activa(palabras)
            ok = sale == quiero; fallos += not ok
            print(f"{'ok ' if ok else 'MAL'} {voz:6} {f!r:32} {'ACTIVA' if sale else 'no':6} {[(p, round(c, 2)) for p, c in palabras]}")
print(f"{fallos} fallos")
sys.exit(1 if fallos else 0)
