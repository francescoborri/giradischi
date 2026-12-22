<p align="center">
  <img src="docs/logo.svg" width="96" alt="">
</p>

<h1 align="center">Giradischi</h1>

<p align="center">
  Un widget per la Home di Android che mostra e controlla quello che stai ascoltando,<br>
  da qualsiasi app: musica, podcast, video.
</p>

<p align="center">
  <a href="https://github.com/francescoborri/giradischi/releases/latest"><b>Scarica l'APK</b></a> ·
  <a href="README.md">English</a>
</p>

---

<p align="center">
  <img src="docs/screenshots/app.png" width="300" alt="L'app, con l'anteprima del widget">
  &nbsp;&nbsp;
  <img src="docs/screenshots/style-cover.png" width="420" alt="Lo stile Copertina del widget">
</p>

## Funzioni

- **Funziona con qualsiasi app multimediale** che mostri i controlli nella notifica: YouTube Music, YouTube, app di podcast e radio, lettori video…
- **La copertina diventa lo sfondo**, con l'effetto che preferisci: il widget cambia colore a ogni brano.
- **Sei stili per il widget e cinque per lo sfondo**, più il carattere Normale, Poster o Serif in tre grandezze, con titoli fino a due righe, con l'anteprima dal vivo nell'app.
- **Un aspetto per ogni app**: salva stile, sfondo e testo come temi e scegli quale tema usa ogni app; le altre restano sul Predefinito.
- **Mostra dove va l'audio**: altoparlante, cuffie, Bluetooth, trasmissione.
- **"Riprendi su…"** quando non suona niente: un tocco e riparte l'ultima app.
- **Scegli tu quali app mostrare**, così i vocali e i video nelle chat non prendono il posto della musica.
- **Leggera, riservata e libera**: niente Internet, pubblicità o tracciamento, circa 150 KB.
- In italiano e in inglese.

## Stili

| | |
|:-:|:-:|
| <img src="docs/screenshots/style-big-play.png" width="400"><br>Play grande | <img src="docs/screenshots/style-minimal.png" width="400"><br>Minimal |
| <img src="docs/screenshots/style-cover.png" width="400"><br>Copertina | <img src="docs/screenshots/style-disc.png" width="400"><br>Disco |
| <img src="docs/screenshots/style-line.png" width="400"><br>Linea | <img src="docs/screenshots/style-buttons-right.png" width="400"><br>Tasti a destra |

## Sfondi

| | |
|:-:|:-:|
| <img src="docs/screenshots/bg-film.png" width="400"><br>Pellicola | <img src="docs/screenshots/bg-blurred.png" width="400"><br>Sfocata |
| <img src="docs/screenshots/bg-side-fade.png" width="400"><br>Dissolvenza | <img src="docs/screenshots/bg-solid.png" width="400"><br>Tinta unita |
| <img src="docs/screenshots/bg-system.png" width="400"><br>Sistema (segue i colori dello sfondo del telefono) | |

## Temi

Un tema è uno stile, uno sfondo e un carattere. Creane quanti vuoi e scegline uno per ogni app: il widget cambia aspetto con l'app che suona.

<p align="center">
  <img src="docs/screenshots/themes.png" width="380" alt="La scelta del tema per un'app">
</p>

## Installazione

Giradischi richiede **Android 13 o successivo**.

1. Dal telefono, scarica `giradischi-vX.Y.Z.apk` dall'[ultima release](https://github.com/francescoborri/giradischi/releases/latest).
2. Aprilo. Android chiede di consentire l'installazione di app dal browser o dal gestore file: consentila per questa installazione.
3. Apri Giradischi e tocca **Concedi l'accesso** (in [Privacy](#privacy) il perché).
4. Aggiungi il widget: tieni premuto sulla Home → **Widget** → **Giradischi**.

### Se Play Protect blocca l'installazione

Su alcuni telefoni Google Play Protect ferma l'installazione con "App bloccata per proteggere il dispositivo". Lo fa con le app installate da browser, chat o gestore file che chiedono l'accesso alle notifiche, che a Giradischi serve per vedere cosa sta suonando (vedi [Privacy](#privacy)). Puoi installarla in uno di questi due modi:

- **Sospendere Play Protect per l'installazione:** nel Play Store, tocca la tua foto del profilo → **Play Protect** → ⚙ → disattiva **Scansiona app con Play Protect**. Installa Giradischi, poi **riattiva subito la scansione**.
- **Installarla da un computer con [adb](https://developer.android.com/tools/adb):** attiva il **Debug USB** nelle Opzioni sviluppatore del telefono, collegalo con un cavo e lancia `adb install giradischi-vX.Y.Z.apk`. Alla fine disattiva il Debug USB.

### Aggiornamenti

Giradischi non usa Internet, quindi non può controllare da solo se ci sono nuove versioni. Per essere avvisato, aggiungi questo repository a [Obtainium](https://github.com/ImranR98/Obtainium), che segue le release di GitHub e installa gli aggiornamenti. In alternativa, segui le release del repository su GitHub.

Ogni release ha anche un file `.sha256`, per verificare che l'APK scaricato sia quello pubblicato.

## Privacy

Giradischi **non ha il permesso di accedere a Internet**: non può inviare niente a nessuno.

Chiede una sola cosa, **l'accesso alle notifiche**. Android dà l'elenco delle sessioni multimediali (cosa sta suonando e i tasti play/pausa) solo alle app con questo accesso. Giradischi lo usa solo per questo: non legge, non conserva e non mostra le tue notifiche. Puoi togliere l'accesso quando vuoi dalle impostazioni di sistema.

Sul telefono conserva solo le tue impostazioni e il titolo e la copertina dell'ultima cosa che hai ascoltato, per la riga "Riprendi su…".

## Compilare dai sorgenti

Servono JDK 21 o successivo e l'Android SDK (piattaforma 37).

```bash
git clone https://github.com/francescoborri/giradischi.git
cd giradischi
./gradlew assembleDebug
```

L'APK si trova in `app/build/outputs/apk/debug/`. Le build di debug sono un'app a parte, **Giradischi Dev** (`io.github.francescoborri.giradischi.dev`), quindi si installano accanto a quella pubblicata; con il telefono collegato, `./gradlew installDebug` la compila e la installa. Ha anche una schermata **Strumenti** (la chiave inglese in alto a sinistra) con lo stato in diretta di sessioni e widget, stati di prova per il widget e una modalità screenshot; niente di questo è nella build di release.

Le build di release vengono firmate con una chiave letta dalle variabili d'ambiente `GIRADISCHI_KEYSTORE`, `GIRADISCHI_KEYSTORE_PASSWORD`, `GIRADISCHI_KEY_ALIAS` e `GIRADISCHI_KEY_PASSWORD` (o dalle proprietà Gradle con gli stessi nomi); senza, `assembleRelease` firma con la chiave di debug. Pubblicando un tag come `v1.2.3`, GitHub Actions compila, firma e pubblica la release.

## Contribuire

Segnalazioni e idee sono benvenute nelle [issue](https://github.com/francescoborri/giradischi/issues). Per un bug, indica telefono, versione di Android e app multimediale che stavi usando.

## Licenza

Giradischi è software libero, distribuito con la [GNU General Public License v3.0](LICENSE).
