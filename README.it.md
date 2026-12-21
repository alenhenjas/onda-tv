<div align="center">

<img src="docs/images/logo.png" width="120" alt="Logo ONDA">

# ONDA

**Un browser veloce e senza pubblicità, pensato per il telecomando della TV.**
Interfaccia liquid glass · blocco contenuti integrato · YouTube in 4K · ricerca vocale · puntatore stile Apple

[**Scarica l'APK**](https://github.com/alenhenjas/onda-tv/releases/latest/download/ONDA.apk) ·
[Installazione](#installazione) ·
[Architettura](docs/ARCHITECTURE.md) ·
[Diario di sviluppo](docs/DEVLOG.md) ·
[Prestazioni](docs/PERFORMANCE.md) ·
[English](README.md)

<img src="docs/images/hero.jpg" width="900" alt="Home di ONDA su una TCL Google TV">

</div>

---

## Perché ONDA

Navigare su una smart TV di solito è frustrante: i browser di serie sono lenti, pieni di pubblicità e popup, e pensati per un mouse che la TV non ha. ONDA è un browser per Android TV / Google TV costruito su tre idee:

1. **Il telecomando è il dispositivo di input.** Ogni schermata funziona con frecce, OK e Indietro. Sui siti un puntatore di vetro si muove con le frecce, scorre la pagina ai bordi e sparisce dopo 3 secondi.
2. **La pubblicità non deve arrivare sullo schermo.** Blocco su tre livelli (domini, regole URL, CSS cosmetico) da liste pubbliche, più controllo di popup e reindirizzamenti.
3. **Deve sembrare nativo.** Obiettivo 60 fps su un chip TV di fascia media, misurato con `dumpsys gfxinfo` su hardware reale ([risultati](docs/PERFORMANCE.md)).

## Funzionalità

| | |
|---|---|
| 🏠 **Home in vetro** | Barra di ricerca con suggerimenti, preferiti con icone, riquadro Speedtest fisso, pulsante microfono |
| 🛡️ **Blocco contenuti** | 258.320 domini, 1.918 regole URL, 33 mila regole cosmetiche (EasyList, HaGeZi Pro, StevenBlack) |
| 🪟 **Controllo popup** | I popup aperti da un click diventano schede; quelli pubblicitari vengono scartati; i salti verso altri siti senza un gesto vengono bloccati |
| ▶️ **YouTube** | Si apre in [SmartTube](https://github.com/yuliskov/SmartTube) se installato (4K60 AV1 + HDR, interfaccia semplificata), altrimenti YouTube TV dentro ONDA senza annunci |
| 🖱️ **Puntatore** | Accelerazione basata sul tempo, click con tocco reale, scorrimento ai bordi (verticale e orizzontale), si nasconde dopo 3 s |
| ⬆️ **Frecce** | Navigazione spaziale "a fascio", verifica degli elementi coperti, navigazione dentro i menu, selettore in vetro per le tendine |
| 🎬 **Telecomando video** | Su qualsiasi player HTML5: OK pausa, ←/→ avanti/indietro, ↓ pannello con velocità, qualità, audio, sottotitoli, schermo intero |
| 🎙️ **Ricerca vocale** | Usa il servizio vocale Google della TV, con risultati parziali mentre parli |
| 📶 **Speedtest** | Download, upload, ping e jitter sulla rete Cloudflare, con storico |
| 🎞️ **Animazione di avvio** | Una TV anni '50 diventa il globo del browser e poi il logo ONDA — vettoriale, 3,7 s, si salta con un tasto, disattivabile |
| 🔐 **Accessi persistenti** | Cookie e dati restano salvati; popup di accesso Google e banner dei cookie chiusi automaticamente |

L'interfaccia e la ricerca vocale sono in italiano.

## Demo

<div align="center"><img src="docs/images/demo_home.gif" width="800" alt="Navigazione nella home con le frecce"></div>

<a id="installazione"></a>
## Installazione

### A — Direttamente dalla TV con Downloader (senza PC)

1. Installa **Downloader** di AFTVnews dal Play Store della TV.
2. Consenti l'installazione di app: *Impostazioni → App → Sicurezza e limitazioni → Origini sconosciute → Downloader*.
3. Apri Downloader e scrivi `alenhenjas.github.io/onda-tv`
4. Premi **Install ONDA** e poi **Installa** quando Android lo chiede.

### B — Dal PC Windows con un doppio click

1. Sulla TV attiva le *Opzioni sviluppatore* (premi 7 volte *Build sistema operativo Android TV*) e il *Debug USB*.
2. Scarica [`install-windows.bat`](install/install-windows.bat) e aprilo con doppio click.
3. Scrivi l'indirizzo IP della TV e conferma sulla TV. Lo script scarica adb e l'ultimo APK, installa e apre ONDA.

### Consigliato

Per YouTube in 4K installa **SmartTube** (`org.smarttube.stable`) dal [sito ufficiale](https://github.com/yuliskov/SmartTube): ONDA lo riconosce e apre YouTube lì. Si può disattivare dalle *Impostazioni*.

## Come è stato realizzato

Ho progettato ONDA, definito ogni funzione e comportamento, provato ogni build sulla mia TV e guidato il debugging. Il codice è stato scritto con l'aiuto di un assistente AI (Claude di Anthropic) sotto la mia direzione: io stabilisco l'obiettivo, verifico il risultato sul dispositivo e decido cosa cambiare. Il [diario di sviluppo](docs/DEVLOG.md) racconta il processo in modo trasparente, errori compresi.

## Sostieni il progetto

ONDA è gratuito e open source. Se ti è utile, puoi offrirmi un caffè: **[paypal.me/AlenHenjas](https://paypal.me/AlenHenjas)**

## Licenza

Copyright © 2026 **Alen Henjas**. Distribuito con licenza [GNU GPL v3.0](LICENSE): puoi usare, studiare, condividere e modificare ONDA, purché le opere derivate restino aperte con la stessa licenza e mantengano questa nota di copyright. Le liste di filtri di terze parti hanno le proprie licenze: vedi [NOTICE.md](NOTICE.md).

ONDA è un browser generico e non è affiliato a Google, YouTube, TCL, SmartTube o ad alcun sito. Sei responsabile dei siti che visiti e del rispetto delle loro condizioni e della legge.
