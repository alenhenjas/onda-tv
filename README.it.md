<div align="center">

# ONDA

**Due app che rendono di nuovo piacevole una smart TV: un browser e una home, entrambi senza pubblicità e pensati per il telecomando.**

[**Installazione**](#installazione) ·
[Architettura](docs/ARCHITECTURE.md) ·
[ONDA TV nel dettaglio](docs/ONDA-TV.md) ·
[Modello dei dati](docs/DATA_MODEL.md) ·
[Prestazioni](docs/PERFORMANCE.md) ·
[Diario di sviluppo](docs/DEVLOG.md) ·
[English](README.md)

<img src="docs/images/hero_suite.jpg" width="1000" alt="ONDA Browser e ONDA TV su una TCL Google TV">

</div>

---

| | **ONDA Browser** | **ONDA TV** |
|---|---|---|
| Cos'è | Un browser web per il telecomando | Una home che prende il posto di quella che vedi premendo Home |
| A cosa serve | Navigare su qualsiasi sito senza pubblicità, popup o mouse | Mostrare solo le tue app, i tuoi siti e gli ingressi HDMI |
| Versione | 1.3.0 | 1.3.0 |
| Pacchetto · cartella | `com.onda.tv` · [`app/`](app) | `com.onda.home` · [`launcher/`](launcher) |
| Dimensione | 7,3 MB (5 MB sono la lista di blocco) | 0,3 MB, nessuna libreria esterna |
| Requisiti | Android TV / Google TV 7.0+ | Google TV, Android 9+ (Android 14 per le icone nelle impostazioni) |
| Provata su | TCL 50Q7C, Xiaomi TV Box S | TCL 50Q7C |

Ognuna funziona da sola. Insieme, un sito salvato nel browser può stare nella home della TV accanto a Netflix e aprirsi già con l'accesso e il blocco pubblicità attivi.

## Le tre regole

1. **Il telecomando è il dispositivo di input.** Ogni schermata funziona con frecce, OK e Indietro.
2. **La pubblicità non deve arrivare sullo schermo**, né sul web né nella home.
3. **Deve sembrare nativo.** Ogni modifica è misurata su una TV vera di fascia media ([risultati](docs/PERFORMANCE.md)).

## ONDA Browser

<div align="center"><img src="docs/images/demo_home.gif" width="800" alt="Navigazione nella home del browser con le frecce"></div>

| | |
|---|---|
| 🛡️ **Blocco contenuti** | 258 mila domini, 1.918 regole URL, 33 mila regole cosmetiche (EasyList, HaGeZi Pro, StevenBlack) |
| 🪟 **Controllo popup** | I popup aperti da un click diventano schede; quelli pubblicitari vengono scartati; i salti verso altri siti senza un gesto sono bloccati |
| 🖱️ **Puntatore** | Accelerazione basata sul tempo, click con tocco reale, scorrimento ai bordi, si nasconde dopo 3 s |
| ⬆️ **Frecce** | Navigazione spaziale con verifica degli elementi coperti e selettore in vetro per le tendine |
| 🎬 **Telecomando video** | Sui player HTML5: pausa, avanti/indietro, velocità, qualità, audio, sottotitoli |
| ▶️ **YouTube** | In [SmartTube](https://github.com/yuliskov/SmartTube) se installato (4K60 AV1 + HDR), altrimenti YouTube TV dentro ONDA senza annunci nel player e negli elenchi |
| 🏠 **Siti nella home della TV** | OK tenuto premuto su un preferito → *Aggiungi alla home della TV* (con ONDA TV installata) |
| 🎙️ **Ricerca vocale** | Usa il servizio vocale Google della TV |
| 📶 **Speedtest** | Download, upload, ping e jitter sulla rete Cloudflare, con storico |
| 🔐 **Accessi persistenti** | Cookie e dati restano salvati; popup di accesso e banner dei cookie chiusi da soli |

## ONDA TV

<div align="center"><img src="docs/images/demo_ondatv_settings.gif" width="800" alt="Le impostazioni della TV ridisegnate da ONDA TV"><br>
<sub>Le impostazioni originali della TV, ridisegnate dal vivo. Registrazione dalla TCL 50Q7C, nome del Wi-Fi mascherato.</sub></div>

| | |
|---|---|
| 🏠 **Solo ciò che scegli** | Le tue app nel tuo ordine e i siti di ONDA Browser. Niente pubblicità né consigli |
| 🔌 **Ingressi** | Porte HDMI con il nome del dispositivo collegato e l'indicatore di segnale, antenna, AirPlay |
| 🎛️ **Impostazioni in vetro** | L'app originale resta aperta e fa il lavoro; ONDA TV ne ridisegna le pagine sopra |
| ⏻ **Tasto Home e accensione** | Pressione breve: ONDA TV; lunga: pannello rapido di Google TV. Torna da sola a ogni accensione |
| ✖️ **Chiusura completa** | OK tenuto premuto → *Chiudi app*, con “Forza interruzione” del sistema |
| ↩️ **Reversibile** | La home di Google resta installata. Se disattivi il servizio, la TV torna come prima |

<table>
<tr>
<td><img src="docs/images/ondatv_home.jpg" alt="Home di ONDA TV"></td>
<td><img src="docs/images/ondatv_menu.jpg" alt="Menu di un'app"></td>
</tr>
</table>

<img src="docs/images/ondatv_before_after.jpg" alt="Le stesse impostazioni, originali e con ONDA TV">

> **Il permesso di accessibilità.** Android non offre altro modo per usare il tasto Home o leggere la schermata delle impostazioni. Il servizio riceve gli eventi solo dalla home di Google e dalle impostazioni della TV; vede i tasti del telecomando, usa Home e lascia passare gli altri. Le pagine con password restano quelle originali. ONDA TV non ha il permesso di accedere a internet, quindi non può inviare nulla.

## Come funzionano insieme

<img src="docs/images/arch_system.jpg" alt="Schema delle due app e del sistema">

Il browser invia nome, indirizzo e icona del sito a un `ContentProvider` di ONDA TV, che accetta solo app firmate con la stessa chiave. Il riquadro riapre il sito dentro il browser.

<a id="installazione"></a>
## Installazione

### ONDA Browser, direttamente dalla TV

1. Installa **Downloader** di AFTVnews dal Play Store della TV.
2. Consenti l'installazione di app: *Impostazioni → App → Sicurezza e limitazioni → Origini sconosciute → Downloader*.
3. In Downloader scrivi `alenhenjas.github.io/onda-tv`, premi **Install ONDA Browser** e poi **Installa**.

Dal PC: attiva *Opzioni sviluppatore* e *Debug USB* sulla TV, poi apri [`install-windows.bat`](install/install-windows.bat) (Windows) o [`install.sh`](install/install.sh) (macOS, Linux).

### ONDA TV

Serve attivare il suo servizio di accessibilità. L'installatore da PC fa tutto, senza toccare gli altri servizi già attivi:

- **Windows:** [`install-onda-tv-windows.bat`](install/install-onda-tv-windows.bat)
- **macOS / Linux:** [`install-onda-tv.sh`](install/install-onda-tv.sh) `<IP-della-TV>` (con `--remove` annulla tutto)

Senza PC: installa [`ONDA-TV.apk`](https://alenhenjas.github.io/onda-tv/ONDA-TV.apk) con Downloader e attiva *Impostazioni → Sistema → Accessibilità → ONDA TV*. Alcune TV non lo permettono per le app installate fuori dallo store: in quel caso usa il PC.

> ONDA TV è stata provata su un solo modello, la TCL 50Q7C. Se una pagina delle impostazioni non viene riconosciuta, si vede quella originale.

## Come è stato realizzato

Ho progettato ONDA, definito ogni funzione e comportamento, provato ogni build sulla mia TV e guidato il debugging. Il codice è stato scritto con l'aiuto di un assistente AI (Claude di Anthropic) sotto la mia direzione: io stabilisco l'obiettivo, verifico il risultato sul dispositivo e decido cosa cambiare. Il [diario di sviluppo](docs/DEVLOG.md) racconta il processo, errori compresi.

## Sostieni il progetto

ONDA è gratuito e open source. Se ti è utile, puoi offrirmi un caffè: **[paypal.me/AlenHenjas](https://paypal.me/AlenHenjas)**

## Licenza

Copyright © 2026 **Alen Henjas**. Distribuito con licenza [GNU GPL v3.0](LICENSE): puoi usare, studiare, condividere e modificare ONDA, purché le opere derivate restino aperte con la stessa licenza e mantengano questa nota di copyright. Le liste di filtri di terze parti hanno le proprie licenze: vedi [NOTICE.md](NOTICE.md).

ONDA Browser è un browser generico e ONDA TV una home generica: non sono affiliate a Google, YouTube, TCL, SmartTube né alle app o ai siti visibili nelle immagini. Sei responsabile dei siti che visiti e del rispetto delle loro condizioni e della legge.
