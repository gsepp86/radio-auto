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
- 6 temi colore: Blu, Ambra, Verde, Rosso, Viola, Ciano
- riduzione interferenze a 4 livelli (Off, Bassa, Media, Alta) che allarga la
  finestra di cattura (reiezione dei canali adiacenti) e abbassa il rumore di
  fondo, indicata dal badge `IR` in alto
- sensibilita' di ricerca Locale / DX
- impostazioni e preset salvati in `SharedPreferences`

## Sintonizzatore: simulazione e hardware

Il tuner FM/AM di queste autoradio e' controllato dal firmware della MCU e non
e' esposto da un'API Android pubblica. `Tuner.java` contiene quindi un modello
realistico (elenco stazioni, RDS, intensita' del segnale, modello delle
interferenze) usato da tutta l'interfaccia.

Per collegare il tuner reale basta sostituire il contenuto di `Tuner.quality()`,
`Tuner.nearest()` e `Tuner.nextStation()` con le chiamate all'SDK del
produttore della MCU: nessun'altra parte dell'app va modificata.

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
