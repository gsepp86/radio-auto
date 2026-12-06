# Radio Auto

Autoradio per head unit Android (testata su Android 15, Rockchip RK3326,
display 1024x600, interfaccia a schermo intero in orizzontale).

![Anteprima](anteprima.png)

L'anteprima e' un rendering 1:1 dell'interfaccia (stesse coordinate e colori di
`RadioView.java`), generata da CI a partire da `anteprima.svg`.

Interfaccia disegnata interamente su `Canvas` nello spazio di progetto
1024x600 e scalata sul display reale, con:

- frequenza gigante, nome stazione RDS, badge RDS, barra STEREO/MONO
- arco luminoso e spettro animati, con pulsazione del tema
- SEEK- / SEEK+ con scansione animata, precedente / successivo
- bande FM1, FM2, FM3, AM con memorie separate
- griglia di 6 preset per banda + "Preferiti"; tocco lungo su un preset per
  salvare la stazione corrente
- barra inferiore: volume (collegato al volume di sistema), Muto, Ricerca,
  Spettro, Impostazioni, Tema
- 6 temi colore, predefinito **Rosso** (poi Blu, Ambra, Verde, Viola, Ciano)
- caratteri grandi in maiuscolo (stampatello) per la lettura in auto
- volume applicato a tutti gli stream audio, ricerca con tasti media e, se il
  servizio accessibilita' e' attivo, premendo i pulsanti della radio di sistema
  (legge anche la frequenza reale mostrata a schermo)
- riduzione interferenze a 4 livelli (Off, Bassa, Media, Alta) che allarga la
  finestra di cattura (reiezione dei canali adiacenti) e abbassa il rumore di
  fondo, indicata dal badge `IR` in alto
- sensibilita' di ricerca Locale / DX
- impostazioni e preset salvati in `SharedPreferences`

## Collegamento al tuner dell'autoradio

Il tuner di queste head unit non e' un chip I2C separato: l'FM fa parte del
modulo combo **UMW2652** (Wi-Fi/Bluetooth/GNSS/FM Unisoc, driver kernel
`unisocfm` / `fm_drv`) montato accanto al SoC Rockchip RK3326. Il driver espone
un device a caratteri (`/dev/fm`, `/dev/fm0`, ...) comandato con gli ioctl
della famiglia `FM_IOC_MAGIC 0xf5` (POWERUP, TUNE, SEEK, GETRSSI, GETMONOSTERO,
MUTE, POWERDOWN).

L'app lo collega **direttamente**, senza app radio di sistema: all'avvio apre il
nodo FM (cercando anche `/dev/radio0` come tuner V4L2) e da quel momento

- la frequenza mostrata e' quella reale del chip (passi da 50 kHz);
- SEEK+ / SEEK- fanno la ricerca sul chip e mostrano la stazione trovata;
- la barra di qualita' legge l'RSSI reale e STEREO/MONO lo stato del decoder;
- MUTO mette in muto anche l'uscita audio del chip;
- il badge in alto a sinistra diventa `HW` (ambra = `DEMO`);
- il chip e' solo FM: selezionando `AM` l'app avvisa che la banda non esiste.

Il ponte nativo (`app/src/main/cpp/fm.c`) prova le diverse dimensioni della
parola ioctl (kernel a 32 o 64 bit) e, se il nodo non e' il driver FM, usa
l'interfaccia radio V4L2: lo stesso APK va bene per firmware diversi. Se nessun
nodo e' accessibile l'app resta in modalita' DEMO e la ricerca automatica
continua a funzionare come prima.

`Impostazioni > Hardware radio > Collega chip FM (UMW2652)` mostra il driver
usato e permette di scollegarlo (tornando in DEMO). Se il device non e'
leggibile e sulla head unit c'e' il root, l'app prova a impostare i permessi con
`su -c chmod 666 /dev/fm`. Se la radio di sistema e' aperta puo' tenere occupato
il chip: in quel caso chiuderla (o riavviare la head unit) e riprovare.

In alternativa l'app puo' ancora comandare **l'app radio di sistema**, quando
quella e' l'unica via disponibile.

In `Impostazioni > Hardware radio`:

- **Collega / Scollega chip FM (UMW2652)** — collega il chip FM e mostra il
  driver usato; scollegandolo l'app torna in DEMO.
- **Scegli la radio di sistema...** — elenco delle app radio installate;
  selezionandone una l'app le invia i comandi di sintonia (broadcast) e puo'
  aprirla.
- **Apri la radio di sistema** — avvia il tuner originale.
- **Diagnostica hardware** — elenco di modello, build, root, dispositivi
  `/dev` (ttyS, radiotune, fm) con accesso, app radio con servizi/attivita'
  esportati, **manifest dell'app radio con le azioni intent dichiarate**, uscite
  audio e la sezione **Chip FM** (libreria nativa, nodi FM con permessi, moduli
  kernel `unisocfm`/`fm_drv`/`wcn`); il pulsante **Condividi** manda il testo
  allo sviluppatore.

Finche' il chip non e' collegato, l'elenco stazioni e i valori mostrati sono
simulati (`Tuner.java`).

## Se la radio non si sintonizza

1. Installa l'APK e apri l'app: in alto a sinistra il badge deve essere **HW**.
2. Se e' **DEMO** (ambra), apri **Impostazioni** (ingranaggio) → **Hardware
   radio** → **Diagnostica hardware** e leggi la sezione **Chip FM**: dice se
   la libreria nativa e' caricata, quali nodi esistono (`/dev/fm`,
   `/dev/radio0`, ...) e con quali permessi, e quali moduli kernel FM/WCN sono
   caricati.
3. Se un nodo esiste ma non e' accessibile e sulla head unit c'e' il root,
   **Hardware radio** → **Collega chip FM (UMW2652)** imposta i permessi da
   solo. Se resta in DEMO tocca **Condividi** nella diagnostica e invia il
   testo allo sviluppatore.
4. Se il chip e' occupato dall'app radio di sistema, chiudila del tutto (o
   riavvia la head unit) e riapri Radio Auto.
5. In ogni caso puoi usare il tuner originale da **Hardware radio** →
   **Apri la radio di sistema**.

## Build e APK

L'APK viene compilato da GitHub Actions (`.github/workflows/build-apk.yml`) ad
ogni push su `main` e pubblicato come asset della release `build-N`:

- `RadioAuto-debug.apk` — firmato con la chiave di debug, installabile
  direttamente sull'autoradio (Impostazioni > Sicurezza > Origini sconosciute).
- `RadioAuto-release-unsigned.apk` — da firmare con la propria chiave se serve
  una firma stabile per gli aggiornamenti.

L'APK e' anche scaricabile dalla sezione Actions (artifact `RadioAuto-apk`).

## Comandi

| Elemento | Azione |
| --- | --- |
| casa / freccia indietro | va alla home / chiude l'app |
| triangoli grandi | stazione precedente / successiva |
| SEEK- / SEEK+ | scansione verso il basso / l'alto |
| FM1 FM2 FM3 AM | cambia banda e memorie |
| preset 1-6 | sintonizza; tocco lungo salva la stazione corrente |
| Preferiti | elenco delle memorie della banda |
| Muto | azzera e ripristina il volume |
| Ricerca | elenco delle stazioni con intensita' del segnale |
| Spettro | mostra / nasconde lo spettro animato |
| Impostazioni | riduzione interferenze, ricerca DX, stereo, RDS, spettro |
| Tema | cambia la palette (6 colori) |
