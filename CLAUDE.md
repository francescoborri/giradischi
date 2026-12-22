# CLAUDE.md — Giradischi

Istruzioni per Claude (e per chiunque lavori al progetto). Leggile tutte prima di toccare qualcosa.

## Come lavorare con l'utente

- **Rispondi sempre in italiano.** Codice, commenti, messaggi di commit, README e stringhe di base dell'app sono in **inglese**; le traduzioni italiane vanno in `values-it/`.
- Per modifiche di design (stili, layout, schermate) **mostra prima delle anteprime** (SVG/HTML con il widget di visualizzazione) e aspetta la scelta. Quando l'utente sceglie, implementa esattamente quella.
- Se l'utente dice "non installare nulla" o "non toccare il telefono", rispettalo finché non dice il contrario.
- **Chiedi prima di pubblicare una release** (tag `v*`). Commit e push su `main` dopo una modifica richiesta e verificata sono la prassi.
- Messaggi di commit: in inglese, titolo breve + corpo che spiega il perché, e finiscono con la riga `Co-Authored-By` indicata dall'ambiente.

## Cos'è

Giradischi è un widget Android nativo per la Home che mostra cosa sta suonando (qualsiasi app con controlli multimediali nella notifica) e permette di controllarlo.

- Repo pubblico: https://github.com/francescoborri/giradischi. Licenza GPL-3.0.
- Application ID `io.github.francescoborri.giradischi`, minSdk 33, target/compile 37, Kotlin, **niente AndroidX né Compose**: solo viste del framework e il tema di sistema (One UI sui Samsung).
- Lingue: inglese (base) e italiano, con scelta della lingua nell'app (locale per app, `res/xml/locales_config.xml`).
- Senza internet, pubblicità o tracciamento. L'APK release pesa circa 150 KB: tienilo leggero.

## Struttura

```
app/src/main/java/io/github/francescoborri/giradischi/
  MainActivity.kt          app: anteprima dal vivo, accesso notifiche, Tema (schede con stile widget,
                           sfondo e testo), app ammesse con il loro tema, lingua, Informazioni;
                           pannelli dal basso (sheetBody/showSheet)
  WidgetUpdater.kt         costruisce i RemoteViews: State, realState/sampleState/emptyState,
                           views(), setTexts(), setProgress(), anteprime; contiene anche Art (cache
                           delle bitmap) e DefaultArt (copertina predefinita e disco predefinito)
  BackgroundRenderer.kt    bitmap degli sfondi (Film, Sfocato, Sfumato, Tinta unita) e di tile/disc
  Settings.kt              preferenze: temi (Theme = Layout, Background, Font, TextSize), tema per app,
                           app ammesse
  MediaListenerService.kt  NotificationListenerService: sessioni e uscita audio → aggiorna il widget
  SessionHub.kt            sceglie la sessione da mostrare e le invia i comandi
  OutputDevice.kt          nome e icona dell'uscita audio corrente
  LastPlayed.kt            ultimo brano su disco, per "Riprendi su <App>"
  Resumer.kt               riavvia l'ultimo brano via MediaBrowserService (come i controlli di Android)
  AppCatalog.kt            app che possono riprodurre media (candidate per la whitelist)
  ExtraButtons.kt          riempie i due slot di tasti extra (oggi vuoti)
  MediaWidgetProvider.kt   AppWidgetProvider: broadcast play/pausa, avanti, indietro
app/src/main/res/layout/
  widget_l1  Tasti a destra     widget_l3  Play grande (predefinito)   widget_l5  Copertina
  widget_l6  Minimal            widget_l8  Linea                       widget_l9  Disco
  widget_small                  widget piccolo a una riga, uguale per tutti gli stili
  w_chips, w_chips_compact, w_icons, w_progress, w_resume   pezzi riusati dai layout
app/src/debug/             solo build Dev: DevTools.kt, DevToolsActivity.kt, DevReport.kt (rapporto
                           di layout), risorse dev
tools/layout-report.sh     lancia il rapporto di layout sul telefono e ne stampa il risultato
app/src/release/           DevTools.kt "vuoto" (stesse firme, nessun effetto; R8 lo elimina)
docs/screenshots/          immagini del README (style-*.png, bg-*.png)
.github/workflows/         build.yml (assembleDebug a ogni push) e release.yml (sui tag)
```

## Concetti del widget da sapere

- **Un layout per widget, scelto dalla sua misura.** Non usare `RemoteViews(Map<SizeF, RemoteViews>)`: rompe `partiallyUpdateAppWidget`, che si fondeva solo con le azioni di primo livello, e la barra di avanzamento si bloccava. `sizeOf()` / `isLarge()` decidono tra lo stile scelto e `widget_small`.
- One UI dispone il widget più grande (es. 401×218 dp) e poi lo rimpicciolisce (`hsResizeRatio` ≈ 0,83). L'anteprima nell'app usa la misura reale del primo widget grande (`previewSize`); senza widget usa `SIZE_PREVIEW` (360×176).
- **Carattere e grandezza:** RemoteViews non può cambiare il font a runtime. Ogni layout grande ha tre coppie di testi: `title`/`artist` (Normale), `title_p`/`artist_p` (Poster) e `title_s`/`artist_s` (Serif: titolo sottile, artista in corsivo, font di sistema `serif`, cioè Noto Serif; niente file di font). Le coppie Poster e Serif sono nascoste di default (stili `W.PosterTitle`/`W.PosterArtist`, `W.SerifTitle`/`W.SerifArtist`). `setTexts()` ne mostra una (`FONT_TEXTS`) e imposta le grandezze con `setTextViewTextSize`. Basi in `Settings.Layout.titleSp/artistSp`; Poster = titolo ×1,55 e artista 11 sp; Serif = titolo ×1,12; Piccolo/Medio/Grande = ×0,85/1/1,2.
- **Serif in tutto il widget:** con il carattere Serif anche app, uscita audio, separatori, durata e "Riprendi su" sono in serif, con un `TypefaceSpan("serif")` nel testo (`inFont()`; i separatori sono in `SEPARATORS`). Il tempo che scorre è un `Chronometer` e non accetta span: ha un gemello `position_s` (serif, nascosto di default) e `setProgress()` aggiorna entrambi. Il widget piccolo resta senza grazie.
- **Righe:** il titolo va a capo fino a **2 righe** e poi mette i puntini (`W.Title`); l'artista resta su 1 riga; il widget piccolo è tutto su 1 riga. Provato in tutti gli stili con i tre caratteri, anche in Grande, con lo stato forzato "Titolo lungo".
- **Temi per app:** un tema è stile + sfondo + carattere + grandezza. Il **Predefinito** non si elimina e sta nelle chiavi di sempre (`layout`, `background`, `font`, `text_size`); gli altri sono un JSON in `themes`, la mappa app → tema in `app_themes`, il tema aperto nell'app in `editing_theme`. Il widget usa `Settings.themeFor(pkg)` dell'app mostrata (anche in "Riprendi su"); senza app, il Predefinito. I temi sono **schede** attaccate a un unico riquadro che contiene Stile widget, Sfondo e Testo del tema selezionato; la didascalia dell'anteprima è "Anteprima del widget · <tema>"; negli stati forzati della Dev la prima parte diventa "Stato forzato: …" in arancione. La scheda selezionata si unisce al riquadro con raccordi concavi da 10 dp (`TabShape`); la prima, se selezionata, è a filo a sinistra e l'angolo del riquadro è squadrato. Tra due nomi ci sono 40 dp: 20 dp di margine interno per lato, con i raccordi disegnati fuori dalla scheda (la riga ha `clipChildren=false`). Le schede scorrono con i bordi sfumati; il + è fuori dallo scorrimento, la riga mantiene la posizione e la scheda scelta viene portata in vista. Con almeno due temi ogni app ha il tasto del suo tema (sbiadito e inattivo se l'app è spenta), che apre un pannello dal basso con una miniatura per tema.
- Lo **stile Poster** è stato tolto: chi lo aveva passa da solo a Play grande + carattere Poster (`Settings.layout()`).
- Le **azioni su id che un layout non ha vengono ignorate** da RemoteViews: non serve che ogni layout abbia tutte le viste (es. Copertina e Disco non hanno `app_name`/`device_name`).
- `LIVE_ONLY` = viste nascoste quando non c'è niente in riproduzione. Stato inattivo: riga "Riprendi su <App>" (`w_resume`) e copertina desaturata/scurita; ⏮ ⏭ accanto al Play restano sbiaditi (alpha 0,35) e inattivi, così il Play non si sposta (in Play grande stanno nella riga dell'avanzamento, che sparisce). Senza app, `chip_app` e `sep1` sono GONE negli stili grandi, così l'uscita audio prende il posto dell'app.
- Sfondo **Sistema**: colori risolti dal launcher (`tintSystem`, `res/color/sys_*`); ogni nuova vista di testo o icona va aggiunta a `TEXTS`/`ICONS`.
- Le **miniature degli stili** nell'app sono generate dai veri RemoteViews.
- **Disco:** la copertina è un disco quadrato trasparente (`BackgroundRenderer.disc`, raggio 310 px + 30 px di ombra) in una ImageView di 272 dp che esce dal bordo destro (`marginEnd -47dp`, centro a 89 dp dal bordo). ⏮ ▶ ⏭ sono centrati sul perno. Senza copertina si usa `default_disc.xml`, con il vinile centrato sul perno (la `default_cover.xml` normale ha il vinile decentrato).
- **Copertina:** tile a sinistra con i minuti e la linea di avanzamento sul fondo della copertina; icone, testo e tasti centrati a destra.
- **Linea e Disco:** l'app è solo un'icona sul bordo sinistro. Il margine di −4 dp, che allinea al titolo la nota generica, si applica **solo** quando non c'è l'icona vera dell'app (le icone vere arrivano al bordo e verrebbero tagliate).
- Margini degli stili: 18 dp ai lati (Copertina 14 dp), 16 dp sopra e sotto, con i glifi di ⏮/⏭ allineati al testo (righe con margini negativi e `clipToPadding=false`).

## Build

```bash
./gradlew assembleDebug assembleRelease   # compila tutto (Java 21 di sistema, SDK in local.properties)
./gradlew installDebug                    # installa "Giradischi Dev" sul telefono collegato
```

- **Build Dev** (`debug`): `applicationIdSuffix ".dev"`, nome "Giradischi Dev", icona di lancio azzurrina. Si installa **accanto** all'app pubblicata, quindi non serve la chiave di firma né disinstallare niente. Ha la schermata **Strumenti** (tasto chiave inglese): stato dal vivo, stati forzati (Reale, Nessun accesso, Niente in riproduzione, Riprendi su…, Senza copertina, Titolo lungo, Video di 3 ore) e **modalità screenshot** (dati d'esempio fissi). Questi strumenti non esistono nella release.
- **Release** firmata solo se ci sono le variabili `GIRADISCHI_KEYSTORE*`, altrimenti con la chiave debug.

## Versioni e release

- Versione in `app/build.gradle.kts`: `versionName` e `versionCode` (va **sempre** aumentato).
- Pubblicata l'ultima volta: **v0.1.2 (versionCode 3)**. Su `main` ci sono modifiche non ancora rilasciate: carattere e grandezza del testo, rimozione dello stile Poster, margini corretti, nuovi Disco e Copertina, icona dell'app nello stile Linea, temi per app, carattere Serif, titolo su due righe. Per la prossima release proponi 0.2.0 (4) e chiedi conferma.
- Note di rilascio in inglese in `docs/releases/vX.md`: `release.yml` le usa se ci sono, altrimenti genera l'elenco di GitHub.
- Per rilasciare: aggiorna versione → commit "Version X (N)" → `git tag vX && git push origin main vX`. `release.yml` controlla che il tag corrisponda a `versionName` e che `versionCode` sia salito rispetto al tag precedente, poi firma e pubblica APK + `.sha256` su GitHub Releases.
- Firma: il keystore e le password sono **dell'utente** e stanno fuori dal repo (`*.jks` è in `.gitignore`); i 4 segreti di Actions (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) li imposta l'utente. SHA-256 del certificato: `6de6b06be9cafe43f061aa6648d5ce0e6edacea86431cff500a4e434a3c800c1`.

## Prove sul telefono (adb)

- Il telefono è collegato con adb via Wi-Fi. Se `adb devices` è vuoto, chiedi all'utente di ricollegarlo: **l'abbinamento e i codici li fa lui**. Non leggere il terminale per i codici.
- **Prima di qualsiasi cosa sul telefono:** `adb shell settings put system screen_off_timeout 600000` (10 minuti). **Alla fine:** rimetti il valore di prima (di solito `30000`, 30 s), anche se il lavoro si interrompe.
- Prima di interagire controlla che l'utente non stia usando il telefono: `adb shell dumpsys activity activities | grep -m1 topResumedActivity`. Se c'è un'altra app, aspetta.
- **Per verificare i layout usa prima il rapporto**, non gli screenshot: `tools/layout-report.sh` disegna fuori schermo, alla misura reale del widget, tutte le combinazioni (6 stili × 3 caratteri × 3 grandezze × 6 stati: sample, long_title, long_video, resume, empty, no_access) in pochi secondi. Stampa solo quelle con problemi: viste sovrapposte, fuori dal widget, testo tagliato in altezza, testi dell'esempio troncati. Opzioni come `chiave=valore`: `layout=disc,cover`, `font=serif`, `size=L`, `state=long_title`, `w=… h=…` (dp), `small=true` (widget piccolo, 90 dp di altezza), `all=true` (anche quelle a posto, con righe di titolo/artista e margini), `detail=big_play/poster/L/long_title` (ogni vista con posizione e misura in dp), `png=true` (salva anche le immagini, disegnate fuori schermo, in `./report-png/`, ignorata da git), `state=real` (quello che suona davvero; solo se indicato: mai nelle immagini del README). Non tocca lo schermo né le preferenze. Gli screenshot servono per giudicare l'aspetto, non per misurare. Per l'interfaccia dell'app, `adb shell uiautomator dump` dà posizioni e testi delle viste sullo schermo.
- Prova sulla **build Dev**, non sull'app pubblicata. Verifica le modifiche nell'**anteprima dell'app**: l'utente ha detto che basta, non serve controllare il widget in Home.
- Prova **sia con i dati reali sia con quelli d'esempio** (modalità screenshot) e, se serve, con gli stati forzati.
- Preferenze della Dev: `run-as io.github.francescoborri.giradischi.dev` su `shared_prefs/settings.xml` (layout, background, font, text_size, app) e `shared_prefs/dev.xml` (`forced`, `screenshot`). Prima di cambiarle **salvane una copia** e alla fine rimettile com'erano. Dopo averle sostituite: `am force-stop`, avvia l'app, aspetta qualche secondo (la prima apertura a volte mostra ancora le impostazioni vecchie: riavviala).
- Per misurare alla misura reale si può cambiare **temporaneamente** `SIZE_PREVIEW` in `SizeF(401f, 218f)`, segnandolo con un commento `TEMP-TEST`, e rimetterlo a `360f, 176f` prima del commit. Con 401×218 l'anteprima su schermo è il ritaglio `924×502` a `(78, 689)` di uno `screencap` a 1080 px.
- Negli script `adb shell sh -c` non usare `rm`: sposta i file in `/data/local/tmp/park/`.
- Impostazioni di sistema e sicurezza (accesso alle notifiche, batteria, Play Protect) le gestisce l'utente.

## Immagini del README

- Solo con la **modalità screenshot** (copertina predefinita, "Song title", "Headphones") e con l'app in **inglese** (`cmd locale set-app-locales <pkg> --locales en-US`, poi rimetti com'era).
- **Mai** copertine vere, la Home o la barra di stato dell'utente, notifiche o nomi dei suoi dispositivi (es. le sue cuffie).
- Formato attuale: 462 px di larghezza, ritaglio dell'anteprima a 401×218 dp. Stili con sfondo Film; sfondi con lo stile Play grande.
- Le stesse immagini servono a `README.md` e `README.it.md`; tieni allineati i due README. `app.png` (432 px, l'app dalla cima alla riga degli stili, tema "Night" aperto) e `themes.png` (il pannello "Theme for …") vanno fatte con la Dev che sembra la release: cambia **temporaneamente** `app_name` in `src/debug/res/values/dev.xml` e fai restituire `null` a `DevTools.headerButton` (commento `TEMP-TEST`), poi rimetti tutto.

## Privacy e sicurezza

- Nei commit e nei file usa solo l'indirizzo noreply di GitHub già configurato in git, **mai** l'email personale dell'utente.
- Non inserire mai password, chiavi o token da nessuna parte e non chiedere di leggerli.
- Non mettere dati personali in richieste verso servizi esterni.

## Decisioni di design già prese

- Stili widget: Tasti a destra, Play grande (predefinito), Copertina, Minimal, Linea, Disco. Sfondi: Film (predefinito), Sfocato, Sfumato laterale, Tinta unita, Sistema.
- Impostazioni uguali per tutti i widget, ma l'aspetto dipende dal **tema dell'app** che suona (schede del tema su un unico riquadro, tasto del tema nella riga dell'app, scelta in un pannello dal basso). Il widget piccolo segue solo lo sfondo del tema.
- Le app mostrate sono una **whitelist** ("App nel widget"); le candidate arrivano da AppCatalog e dalle app viste suonare.
- Stato inattivo: "Riprendi su <App>" + copertina desaturata.
- Toccare l'uscita audio non apre niente (è stato tolto).
- Icona dell'app: "Vinile" adattiva. Copertina predefinita: un disco che esce dall'angolo in basso a destra su fondo verde petrolio con bagliore arancione.
- App: intestazione con logo, nome e sottotitolo "Cosa ascolti?" / "Listening to?", tasto ⓘ per un pannello Informazioni dal basso. Lingua come controllo a segmenti, righe delle app compatte.
- Il README ha una sezione Play Protect con solo due opzioni: mettere in pausa Play Protect o installare con adb. La libreria FreeDroidWarn è stata **rifiutata**.
- Stile Disco "disco nel disco" come variante a parte: **abbandonato**.
