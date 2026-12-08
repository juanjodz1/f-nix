# Prueba en el PC de la gramática de «Oye Jarvis» con voz sintética (espeak-ng).
# Uso (fish):  python3 -m venv /tmp/v; /tmp/v/bin/pip install vosk
#              /tmp/v/bin/python pruebas-pc/vosk/probar_gramatica.py <carpeta vosk-model-small-es-0.42>
# Necesita espeak-ng y sox:  sudo pacman -S espeak-ng sox
import sys, json, wave, subprocess, vosk
vosk.SetLogLevel(-1)
m = vosk.Model(sys.argv[1])
# Misma gramática que GRAMATICA en app/src/main/java/com/jarvis/movil/activacion/DetectorFrase.kt
G = json.dumps(["oye jarvis", "javier", "travis", "marvin", "darwin", "carlos", "jarabe", "elvis", "oye", "hoy", "[unk]"])
frases = ["oye jarvis", "oye, jarvis", "oye jarvis qué hora es", "oye javier", "oye marvin", "oye travis", "hoy hace calor", "jarvis", "oye mira esto", "el carro de travis", "oye harbis", "oye yarvis", "oye jardín", "oye carlos"]
for voz in ["es", "es-419"]:
  for f in frases:
    subprocess.run(["espeak-ng","-v",voz,"-s","150","-w","t.wav",f],check=True)
    subprocess.run(["sox","t.wav","-r","16000","-c","1","-b","16","t16.wav"],check=True,capture_output=True)
    w = wave.open("t16.wav"); r = vosk.KaldiRecognizer(m, 16000, G); r.SetWords(True)
    r.AcceptWaveform(w.readframes(w.getnframes()) + b"\0"*16000)
    res = json.loads(r.FinalResult())
    print(f"{voz:6} {f!r:28} -> {res.get('text')!r:24} {[ (x['word'], round(x['conf'],2)) for x in res.get('result',[])]}")
