# NicoStream Android

Client per Android e Android TV / Google TV, con icona condivisa con iOS, con player nativo Media3, Home con anteprime silenziose, preferiti e Continua a guardare.

## Download e aggiornamenti

Scarica [NicoStream.apk dall’ultima release](https://github.com/theappartment/nicostream-android/releases/latest/download/NicoStream.apk).

Dopo la prima installazione, usa **Impostazioni → Controlla aggiornamenti**. L’app controlla anche automaticamente una volta al giorno quando sei nella Home. Download e installazione richiedono una scelta esplicita; Android mostra la propria conferma e può chiedere di autorizzare NicoStream a installare aggiornamenti.

Prima dell’installazione vengono verificati SHA-256, dimensione, nome del pacchetto, versione e certificato di firma. Le release ufficiali conservano l’identità `com.nicostream.demo`, così si aggiornano sopra la demo già installata mantenendo dati e preferenze. Le versioni di sviluppo firmate con altre chiavi non possono sostituire un’installazione ufficiale.

La chiave privata di firma non è contenuta in questo repository. `official-signing.sha256` contiene solo l’impronta pubblica del certificato.

## Uso

- **Serie TV:** scheda a due colonne ispirata a iPad, episodi subito visibili con anteprime e avanzamento. Il filtro sopra la lista cambia stagione; all’apertura viene scelta quella da riprendere o la prima disponibile.

- Android 8 / API 26 o successivi. Touch e telecomando supportati.
- La demo locale include due film aperti della Blender Foundation; non richiede un server.
- Per i cataloghi degli addon serve un motore VPS compatibile: il server ufficiale `https://nicostream.theappartment.it` è già configurato e non è modificabile dall’interfaccia. Un nuovo dispositivo va autorizzato una sola volta con la chiave privata; poi il collegamento è automatico a ogni apertura. Il server e le credenziali personali non sono inclusi nell’APK.
- **Cerca** interroga insieme Stream4me / StreamingCommunity sul dispositivo e ToonItalia sul motore VPS. Ogni scheda indica la sorgente e conserva il suo percorso originale. Un servizio non disponibile non elimina i risultati dell’altro.
- **Catalogo → Program Feed** usa il parser e il resolver condivisi con iOS: palinsesto per giorno/lingua, canali rapidi e impostazioni del feed. I video compatibili partono nel player nativo con gli header della sorgente; le pagine senza un video nativo vengono segnalate. Le schede della home mostrano gli stemmi dei club riconosciuti, il logo F1 per Formula 1 e i loghi ATP/WTA per il tennis. Le dirette non salvano punti di ripresa. Nelle impostazioni Program Feed, **Proposte di oggi nella home** mostra/nasconde anche la riga **Program Feed · Oggi** nella home **Scopri**, con eventi in italiano futuri e in corso stimati; richiede Android 0.3.5 e il motore aggiornato.
- **Domini sorgenti:** la VPS aggiorna automaticamente l’indice ufficiale Stream4me; Android segue il dominio corrente di StreamingCommunity per Home, ricerca e puntate. Preferiti e riprese vengono riallineati. In caso di errore si conserva l’ultima copia valida. Puoi forzare il controllo da **Impostazioni → Aggiorna domini sorgenti**.
- La cronologia e i punti di ripresa sono salvati sul dispositivo.
- Telecomando nel player: sinistra/destra scelgono i pulsanti; su porta alla barra temporale, dove sinistra/destra spostano di dieci secondi. A comandi nascosti, la prima pressione li mostra.

## Compilazione

Richiede Java 17 o successivo e Android SDK 35. Il Gradle Wrapper è incluso.

```sh
./gradlew testDebugUnitTest assembleDebug
```

Su Windows usare `gradlew.bat`. Impostare `ANDROID_HOME` per il percorso dell’SDK.

GitHub Actions esegue test e build di sviluppo per push e pull request. Gli artefatti CI sono build di sviluppo, non release ufficiali firmate per aggiornare le installazioni esistenti.

## Pubblicare una versione ufficiale

Aggiornare `version.properties` con un `versionCode` crescente e una versione semantica, poi scrivere le note in `RELEASE_NOTES.md`.

Su una macchina con la chiave ufficiale e GitHub CLI autenticata:

```sh
python3 release.py --publish
```

La chiave può essere fornita tramite `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` e `ANDROID_KEY_PASSWORD`. Il comando controlla il certificato, compila e testa, poi pubblica `NicoStream.apk`, `nicostream-update.json` e `SHA256SUMS` in una release GitHub. Non generare una chiave sostitutiva per aggiornare app già distribuite: il certificato deve restare quello atteso.

Per compilare e verificare senza pubblicare, eseguire `python3 release.py`.

## Struttura

- `src/`: interfaccia, player, trasporto della sessione locale e aggiornamenti.
- `tests/`: test del catalogo, cronologia, richieste e contratto degli aggiornamenti.
- `res/`, `assets/`: risorse dell’app e catalogo demo.
- `release.py`: build e pubblicazione delle release ufficiali.

Questo repository contiene il client Android. Il motore addon e l’app iOS sono mantenuti separatamente; i contratti del client restano compatibili con il progetto condiviso.

## Opening and TV presentation (0.4.0)

Startup shows a short, skippable NicoStream logo animation over the real Home. It respects disabled system animations. Startup no longer launches a Kodi/Stream4me root job; provider metadata and Program Feed load independently, and explicit addon browsing still uses the engine normally. The access-key screen remains available on unconfigured devices.

Home shelves and catalog grids reserve space for scaled focused cards. Vertical focus navigation centers the active item within the content viewport, including the final row. Player controls keep their existing navigation.

## Top 10 hero carousel (0.5.0)

The hero selects up to eight available previews from the published Top 10. Home metadata is supplemented by at most ten title detail lookups per activity/provider; stable IDs are checked before joining title, artwork and preview. Missing or failed previews are skipped. The first title displays artwork before its video; one paused successor is prepared in memory and promoted on the next transition. No preview playlists, tokens or cookies are saved to disk.

From 0.5.1, rotation follows the actual end of each trailer while visible (without the previous 18-second rotation or 60-second playback cutoff), pauses while hero controls hold focus, and supports previous/next buttons. Leaving Home, backgrounding the app or scrolling away releases standby playback. Preview audio remains disabled and video zoom remains fixed at 150%. Main playback and history are separate.

## Crisp recent-addition poster labels (0.6.0)

A red/white footer detector proposes candidate poster bands; bundled on-device Latin text recognition must confirm the exact Aggiunto di recente label before changing its presentation. PosterImageView then covers the original low-resolution band and draws a native red rectangle and antialiased white text using the displayed image matrix, including center-cropped images. Uncertain results retain the original artwork.

Recognition runs off the UI thread, is serialized and deduplicated per image URL, and caches both positive and negative results in memory. The Latin model is bundled for immediate use, including sideloaded TVs; poster images are not uploaded for recognition. The original bitmap is unchanged. Synthetic tests cover compressed/white-heavy bands, ordinary red artwork, aspect ratios and exact label confirmation. Original catalog artwork is not bundled in tests or the app.

## Split search, suggestions and recent queries (0.7.0)

The search screen keeps text input, local history and up to eight text suggestions in the left half; the right half contains actual title cards with artwork. Local Home/favorite metadata is available immediately. StreamingCommunity metadata autocomplete starts after 550 ms and at least two characters, with one request in flight and stale responses discarded. Typing never launches ToonItalia/Kodi jobs. Explicit Search combines StreamingCommunity and ToonItalia and updates the same right-hand grid, with cancellation and partial-provider error messages.

The latest twelve submitted/chosen queries persist in device-private preferences, with case/diacritic deduplication, long-press removal and clear-all. Up to sixty public title/label records supplement suggestions; no cookies, headers or signed playback URLs are cached with them. Query and result state survives opening a title and returning within the activity. TV navigation treats the two columns separately and preserves caret movement in the input.

### Canali rapidi personali

Apri **Impostazioni → Account NicoFlix** per accedere con il tuo account, poi
**Dirette → Canali rapidi → Gestisci** per aggiungere, modificare, ordinare o
rimuovere i canali HTTPS. Senza accesso, la sezione dei canali rapidi è nascosta.
La lista è privata per account, cifrata e salvata solo su questo dispositivo:
non si trasferisce automaticamente su Mac o altri dispositivi Android.
La voce Dirette è dopo Serie TV; nei giorni del palinsesto trovi Italiano per primo.

Su Android TV, giorni, lingue e singoli programmi sono card in griglia come nella Home, navigabili con il telecomando.


## Guarda sulla TV (0.13.3)

Da NicoFlix Light su iPhone/iPad (build 26 o successiva), premi **Guarda su…** e scegli la nostra app Android TV. Prima associa il telefono tramite il QR in **Impostazioni → Connessione → Guarda sulla TV · Telecomando**. Telefono e TV devono essere sulla stessa rete Wi-Fi, con NicoFlix aperta e la TV già autorizzata al catalogo.

Il comando dal player invia il minuto corrente; il telefono va in pausa soltanto dopo la conferma del destinatario. Supporto iniziale a StreamingCommunity on demand, fuori da Together. Le chiavi individuali sono cifrate nel Keystore Android e revocabili dalle impostazioni. Non richiede Chromecast, VPN o un nuovo servizio VPS. Il trasferimento completo di un video reale fra dispositivi fisici resta da verificare; sono stati verificati protocollo, UI e comandi del ricevitore su emulatore.


## Continua a guardare condiviso (0.13.4)

Accedi con lo stesso account verificato usato su Mac/iPhone/iPad. I progressi StreamingCommunity, i completamenti e le rimozioni dalla riga Continua a guardare si aggiornano in background. La cronologia senza account resta separata: puoi importarla da **Impostazioni → Account NicoFlix → Importa cronologia da questo dispositivo**. Gli altri addon restano locali e i preferiti Android non vengono sincronizzati da questa funzione. Non occorrono nuovi servizi sul VPS.

I test Java usano il fixture Apple in `tests/resources/continuing.json`. Il test Firestore locale richiede esplicitamente `NICOFLIX_FIREBASE_EMULATOR=1` e gli emulatori sulle porte 18080/19099; normalmente viene escluso. Non impostare quella variabile per le build di produzione/CI.

## Profili sul televisore (0.13.5)

In **Impostazioni → Account NicoFlix → Aggiungi profilo** puoi salvare altri account su questo dispositivo. Su Android TV, all’avvio compare **Chi guarda?** se esistono più profili salvati; con uno solo l’accesso è automatico. La scelta è a tutto schermo con avatar rotondi e le card **Aggiungi account** e **Ospite** nella stessa fila. Le card supportano D-pad e OK. Il selettore fisso **in alto a sinistra** mostra il profilo attivo e apre la scelta con OK; **Cambia profilo** consente di scegliere anche dalle impostazioni. Si tratta di account distinti, non di sottoprofili dello stesso account.

I refresh token e le etichette dei profili sono cifrati con Android Keystore; le password non vengono conservate. **Continua senza account** conserva le sessioni per il prossimo avvio; **Esci dall’account** rimuove dal dispositivo soltanto il profilo attivo. Ogni account mantiene la propria cache di cronologia e i propri canali rapidi.

Dalla **0.13.6**, la scelta dei profili e il selettore TV mostrano il nickname del documento social `profiles/{uid}`. I nomi si aggiornano in background senza cambiare account o perdere il focus; sono conservati nella cache cifrata anche offline. Email e nomi di Firebase Authentication non vengono usati come etichette: se il nickname non è disponibile si mostra **Profilo**.

Il selettore TV della **0.13.6** è un piccolo avatar tondo: foto profilo privata, quando presente, oppure iniziale del nickname. La foto si gestisce da Account su iPhone/iPad ed è una miniatura JPEG fino a 256×256 pixel, letta con la sessione del rispettivo account e conservata nella cache cifrata.

**La tua lista Android** è separata per ogni account e per Ospite. I vecchi preferiti comuni rimangono nella lista Ospite; nessun trasferimento automatico a un utente. I preferiti Android sono locali al dispositivo: la sincronizzazione cloud con i client Apple continua a riguardare Continua a guardare.
