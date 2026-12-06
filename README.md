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

Su queste head unit (RK3326, firmware `auto_rk`, MCU IAP90) il tuner FM/AM **non
ha un'API Android pubblica**: lo pilota solo l'app radio di sistema, che parla
direttamente con la MCU. Per questo l'app mostra il badge `DEMO` accanto al
titolo finche' non viene collegata, e `HW` quando una radio di sistema e'
selezionata.

In `Impostazioni > Hardware radio`:

- **Scegli la radio di sistema...** — elenco delle app radio installate;
  selezionandone una l'app le invia i comandi di sintonia (broadcast) e puo'
  aprirla.
- **Apri la radio di sistema** — avvia il tuner originale.
- **Diagnostica hardware** — elenco di modello, build, root, dispositivi
  `/dev` (ttyS, radiotune, fm) con accesso, app radio con servizi/attivita'
  esportati, **manifest dell'app radio con le azioni intent dichiarate** (i
  comandi che accetta), uscite audio; il pulsante **Condividi** manda il testo
  allo sviluppatore. Con le azioni scoperte l'app invia gia' i comandi di
  sintonia (vedi `Hardware.sendTune`).

Finche' non e' collegata, l'elenco stazioni e i valori mostrati sono simulati
(`Tuner.java`).

## Come far funzionare davvero la radio

1. Installa l'APK e apri l'app: in alto a sinistra deve esserci il badge
   **DEMO** (ambra).
2. **Impostazioni** (in basso, ingranaggio) → **Hardware radio** →
   **Diagnostica hardware**. Attendi l'analisi (pochi secondi).
3. Tocca **Condividi** e invia il testo (o fai uno screenshot della finestra).
   Contiene: modello e build, root si'/no, dispositivi `/dev` seriali, **app
   radio di sistema con servizi e activity esportati**, uscite audio.
4. Con quel testo si implementa nell'app il comando esatto della MCU (o il bind
   al servizio dell'app radio di sistema) e si pubblica la build che sintonizza
   davvero, con il badge **HW**.
5. Nel frattempo puoi gia' usare il tuner originale: **Impostazioni** →
   **Radio di sistema** (o *Hardware radio → Apri la radio di sistema*), e
   scegliere dalle stesse voci quale app radio e' quella giusta.

Variante senza app di sistema (solo se la diagnostica mostra root disponibile e
un `ttyS*`): si legge il traffico della MCU mentre l'app originale cambia
stazione, si ricava il protocollo e lo si replica nell'app.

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
