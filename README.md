# WiFi Logger

App Android nativa (Kotlin + Jetpack Compose + Material 3) che registra tutte le reti WiFi rilevate dal telefono in un database locale (Room). Mostra le reti in una tabella ordinabile e filtrabile, lo storico del segnale e le statistiche per operatore, produttore, banda e sicurezza.

Nessun tracciamento né analytics: i dati restano sul dispositivo, a meno che tu non li esporti.

---

## Requisiti

- **Android Studio** Ladybug (2024.2) o successivo, che include il JDK 17/21
- **Android SDK 35** (Android Studio lo propone al primo avvio)
- Un telefono con Android 8.0 (API 26) o superiore
- Connessione a Internet alla prima compilazione (Gradle scarica le dipendenze)

Versioni usate: AGP 8.7.3, Gradle 8.11.1, Kotlin 2.0.21, Compose BOM 2024.12.01, Room 2.6.1, Paging 3.3.5, MPAndroidChart 3.1.0.

---

## Compilare con Android Studio

1. Estrai lo zip e scegli **File → Open** sulla cartella `WiFiLogger`.
2. Attendi la fine della sincronizzazione di Gradle (barra in basso). Se ti viene chiesto di installare l'SDK 35 o i build tools, accetta.
3. **APK di debug:** menu **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
   Al termine, fai clic su *locate* nella notifica: il file è in
   `app/build/outputs/apk/debug/app-debug.apk`.
4. **APK di release firmato:** **Build → Generate Signed App Bundle / APK… → APK**, crea o scegli un keystore, seleziona la variante `release`.
   Il file è in `app/release/app-release.apk` (oppure `app/build/outputs/apk/release/`).
5. Per installarlo direttamente: collega il telefono con il debug USB attivo e premi **Run ▶**.

## Compilare da riga di comando

Dalla cartella del progetto (serve `ANDROID_HOME` impostato, oppure un file `local.properties` con `sdk.dir=/percorso/Android/Sdk`; Android Studio lo crea da solo):

```bash
# macOS / Linux
./gradlew assembleDebug
# Windows
gradlew.bat assembleDebug
```

Risultato: `app/build/outputs/apk/debug/app-debug.apk`

### Release firmato

1. Crea un keystore (una volta sola, da conservare con cura):

   ```bash
   keytool -genkeypair -v -keystore wifilogger-release.jks -alias wifilogger \
     -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Copia `keystore.properties.example` in `keystore.properties` e inserisci password e alias.
   Il file `.jks` va nella cartella principale del progetto (o indica un percorso diverso in `storeFile`).
   `keystore.properties` e i `.jks` sono già in `.gitignore`.
3. Compila:

   ```bash
   ./gradlew assembleRelease
   ```

   Risultato: `app/build/outputs/apk/release/app-release.apk` (minificato con R8 e firmato).
   Senza `keystore.properties` ottieni `app-release-unsigned.apk`, che non si può installare finché non lo firmi.

## Installare sul telefono

**Con adb** (debug USB attivo in *Impostazioni → Opzioni sviluppatore*):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

**Trasferendo il file:** copia l'APK sul telefono (cavo, Drive, Telegram, e-mail…), aprilo dal file manager e consenti l'installazione da origini sconosciute per quell'app quando Android lo chiede.

Nota: un APK di debug e uno di release firmati con chiavi diverse non si sovrascrivono a vicenda. Disinstalla prima la versione precedente (perderai i dati, quindi esportali se ti servono).

---

## Compilare con GitHub Actions

Il workflow `.github/workflows/build.yml` compila l'APK a ogni push su `main`/`master`, a ogni pull request e su richiesta (*Actions → Build APK → Run workflow*).

- **APK di debug:** a fine esecuzione lo trovi in *Actions → (esecuzione) → Artifacts → wifilogger-debug-apk*. È uno zip che contiene l'APK.
- **APK di release firmato (facoltativo):** in *Settings → Secrets and variables → Actions* aggiungi quattro secret:
  - `KEYSTORE_BASE64`: il keystore codificato, ottenuto con `base64 -w0 wifilogger-release.jks` (su macOS: `base64 -i wifilogger-release.jks`);
  - `KEYSTORE_PASSWORD`;
  - `KEY_ALIAS`;
  - `KEY_PASSWORD`.
- **Release pubblica:** crea un tag che inizia con `v` (es. `git tag v1.0.0 && git push --tags`, oppure *Releases → Draft a new release*). Gli APK vengono allegati automaticamente alla Release.

Non caricare mai il file `.jks` o `keystore.properties` nel repository: sono già esclusi da `.gitignore`.

---

## Struttura del progetto

```
app/src/main/
├── AndroidManifest.xml
├── assets/
│   ├── oui.csv                    database OUI ridotto (prefisso MAC → produttore)
│   └── default_ssid_rules.json    regole SSID → operatore predefinite (Italia)
├── java/com/wifilogger/app/
│   ├── WifiLoggerApp.kt           Application
│   ├── AppContainer.kt            DI manuale
│   ├── MainActivity.kt
│   ├── data/
│   │   ├── db/                    entità Room, DAO, database
│   │   └── repository/            reti, impostazioni (DataStore), regole SSID, query dinamiche
│   ├── domain/                    parsing ScanResult, OUI, stima operatore, modelli
│   ├── service/                   WifiScanner, Foreground Service, notifica, BootReceiver
│   ├── ui/                        Compose: reti, dettaglio, statistiche, impostazioni, onboarding
│   └── util/                      permessi, formattazione, CSV, export
└── res/
```

## Come funziona la raccolta

- **App aperta:** scansione ogni 30 s / 60 s / 2 min (impostabile). Il pull-to-refresh avvia una scansione manuale.
- **In background:** un Foreground Service di tipo `location` mantiene attivo lo scanner, con una notifica persistente (reti salvate, reti nel raggio, pulsante **Interrompi**).
- **Raccolta passiva:** un `BroadcastReceiver` su `SCAN_RESULTS_AVAILABLE_ACTION` registra anche le scansioni avviate dal sistema o da altre app.
- **Upsert:** se il BSSID esiste aggiorna ultimo rilevamento, RSSI, contatore e posizione; altrimenti inserisce una nuova riga. Ogni rilevamento finisce anche nella tabella `observations`, da cui nasce il grafico del segnale.
- **Deduplica:** i risultati che Android riconsegna dalla cache (stesso timestamp) non vengono contati due volte.
- **Prestazioni:** la tabella usa Paging 3 con query SQL indicizzate (`bssid`, `lastSeen`, `firstSeen`, `ssid`, `operator`, `vendor`), quindi resta fluida anche oltre 10.000 reti.

## Novità della versione 1.1

- Menu **Ordina per** (icona in alto nella scheda Reti): potenza, nome, sicurezza (dalla più debole), operatore, banda, date, volte vista.
- **Grafici interattivi**: tocca una fetta, una barra o un punto per vedere l'elenco delle reti di quella voce, anche le fette piccole ("Altri" compreso).
- **Nomi dei produttori** ripuliti (es. "HUAWEI TECHNOLOGIES CO.,LTD" diventa "Huawei") e nuove regole SSID (es. `FSWB…` → Fastweb, `Alice-…` → TIM). La build su GitHub scarica automaticamente l'elenco OUI completo IEEE.
- Filtri **Nascondi reti nascoste** e **Solo possibili ponti radio**.
- **Possibili ponti radio a 5 GHz**: stima basata su estensioni nel beacon (Ubiquiti, MikroTik, Cambium), produttore, nome della rete, frequenze fuori dai canali standard o nella banda alta 5,8 GHz, SSID nascosto. Le reti segnalate hanno un'icona ad antenna e un riquadro con i motivi nel dettaglio. È un indizio, non una certezza: i ponti radio usano antenne direttive e un telefono li vede solo se si trova nel fascio o molto vicino; alcuni protocolli proprietari (es. airMAX, NV2) possono non trasmettere beacon WiFi standard.
- Chiave di firma di debug fissa (`app/debug-key.p12`, pubblica e valida solo per i test): gli APK compilati da GitHub si installano uno sopra l'altro mantenendo i dati.

## Riconoscimento operatore

1. **SSID:** regole regex modificabili in *Impostazioni → Regole SSID*. C'è un campo per provare un SSID e, dopo ogni modifica, l'operatore di tutte le reti salvate viene ricalcolato.
2. **OUI:** primi 3 byte del BSSID cercati in `assets/oui.csv`. Se il secondo bit del primo byte è 1 (MAC amministrato localmente), la rete viene marcata **MAC randomizzato**.
3. Se nessun metodo trova una corrispondenza: **Sconosciuto**.

Il file `oui.csv` incluso contiene circa 235 prefissi dei produttori più comuni (AVM, Technicolor, Sagemcom, Arcadyan, Huawei, ZTE, TP-Link, Netgear, ASUS, Ubiquiti…). È un database **ridotto e non verificato riga per riga**. Per un riconoscimento completo e affidabile sostituiscilo con il file ufficiale IEEE, che il parser legge senza modifiche:

```
https://standards-oui.ieee.org/oui/oui.csv   →   app/src/main/assets/oui.csv
```

---

## Limitazioni note

**Throttling delle scansioni (Android 9+)**
- In primo piano un'app può avviare al massimo **4 scansioni ogni 2 minuti**. Con l'intervallo a 30 s la quota si esaurisce subito, quindi un pull-to-refresh fatto in quel momento può essere rifiutato: l'app lo segnala e mostra i risultati più recenti.
- In background **tutte le app insieme** possono avviare circa **1 scansione ogni 30 minuti**. Per questo l'app registra anche i risultati passivi (scansioni di sistema, di altre app, connessioni). La frequenza reale dei dati in background dipende quindi dal sistema.
- Su alcuni telefoni il throttling si può disattivare in *Opzioni sviluppatore → Limitazione scansione Wi-Fi*.

**Permessi e localizzazione**
- Senza **posizione precisa** e con la **localizzazione di sistema spenta**, Android restituisce liste vuote: l'app mostra un avviso in questi casi.
- Per la scansione in background affidabile e per l'avvio all'accensione serve la posizione **"Consenti sempre"**.
- Alcuni produttori (Xiaomi, Huawei, Samsung, Oppo…) hanno gestori energetici aggressivi che possono chiudere comunque il servizio. Controlla anche le impostazioni di "avvio automatico" e "app in sospensione" del produttore.

**Consumo batteria**
- Il servizio e il GPS consumano energia. Con l'app in background il GPS non viene usato: la posizione arriva dalla rete o dal provider passivo, ogni 2 minuti. Puoi disattivare il salvataggio GPS nelle impostazioni.
- L'esclusione dall'ottimizzazione batteria migliora la continuità ma aumenta il consumo.

**MAC randomizzati**
- Molti hotspot di telefoni, le reti "guest" e i mesh usano BSSID amministrati localmente. Vengono marcati come *MAC randomizzato* e il produttore non è identificabile.
- Se un dispositivo cambia BSSID nel tempo, compare come reti diverse.

**Altro**
- Gli SSID nascosti compaiono come `<rete nascosta>` finché un rilevamento successivo non rivela il nome.
- Lo storico dei rilevamenti (grafico del segnale) viene conservato per **180 giorni**. La tabella delle reti invece non scade.
- Il grafico mostra al massimo gli ultimi 2.000 rilevamenti del periodo scelto.
- Le statistiche per operatore si basano sull'SSID: un utente che rinomina il router non viene riconosciuto.

---

## Privacy

- Nessuna libreria di tracciamento, analytics o crash reporting.
- Il backup automatico di Android è disattivato (`allowBackup="false"`).
- L'unica uscita dei dati è l'export CSV/JSON che avvii tu.
