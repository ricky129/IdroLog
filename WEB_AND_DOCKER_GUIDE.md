# Guida Tecnica: Front-end Web, Container Docker e Relazione JAR ↔ Container in IdroLog

Questa guida spiega nel dettaglio come **IdroLog** espone la propria interfaccia web, come funziona il sistema di container Docker (lato server vs lato client), quali sono i punti di contatto tra il JAR e il container, e come applicare lo stesso metodo per esporre sul web il front-end di **qualunque programma Java**.

---

## 1. Architettura generale del progetto

IdroLog è un progetto Maven multi-modulo ([pom.xml](pom.xml)) suddiviso in tre moduli:

| Modulo | Ruolo | Packaging | Containerizzato? |
| :--- | :--- | :--- | :--- |
| `idrolog-core` | Modelli dati condivisi (`WeatherSnapshot`, `RiverResponse`, `RainResponse`, `AlertLevel`, `Trend`) | JAR libreria | No (incluso negli altri due JAR) |
| `idrolog-server` | Raccolta dati (scheduler), database SQLite, API REST JSON **e** Front-end Web | Fat JAR (`app-shaded.jar`) | **Sì** (Docker + Docker Compose) |
| `idrolog-client` | Applicazione desktop GUI in JavaFX 25 | Fat JAR (`idrolog-client-1.0-SNAPSHOT.jar`) | **No** (gira sulla JVM locale) |

```mermaid
flowchart TD
    EXT["API esterne (Emilia-Romagna / Open-Meteo)"]
    subgraph DOCKER["Container Docker (idrolog-server)"]
        COLLECTOR["DataCollectorService (scheduler 15m / 60m)"]
        DB["SQLite (/data/idrolog.db)"]
        API["ApiServer (Javalin 7 - porta 7000)"]
        COLLECTOR --> DB
        API --> DB
    end
    EXT --> COLLECTOR
    WEB["Client Web (Browser) - GET /dashboard + /api/*"]
    FX["Client Desktop (JavaFX) - GET /api/* (JSON)"]
    API -- "Porta 7000:7000 (HTML + JSON)" --> WEB
    API -- "Porta 7000:7000 (JSON)" --> FX
```

---

## 2. Come IdroLog espone il front-end sul web

IdroLog **non** usa un server web separato (come Apache o Nginx) né una pipeline frontend Node.js/React separata. Adotta invece il pattern **"Embedded HTTP Server + UI incorporata nel JAR"**.

### 2.1 Il server HTTP embedded (`Javalin 7`)

Nel modulo server ([idrolog-server/pom.xml](idrolog-server/pom.xml)) è inclusa la dipendenza `io.javalin:javalin:7.0.1` (che integra al suo interno un server **Jetty**).
Quando parte il programma in [ServerMain.java](idrolog-server/src/main/java/org/example/idrolog/server/ServerMain.java), vengono avviati nello stesso processo JVM:

1. lo scheduler che scarica i dati ogni 15 e 60 minuti (`collector.start()`);
2. il server HTTP sulla porta `7000` (`apiServer.start(7000)`).

In [ApiServer.java](idrolog-server/src/main/java/org/example/idrolog/server/http/ApiServer.java), Javalin registra due categorie di rotte sullo **stesso server e sulla stessa porta**:

- **Rotte Web UI (HTML)**:
  - `GET /` → redirect automatico a `/dashboard` (`ctx.redirect("/dashboard")`)
  - `GET /dashboard` → restituisce l'intera pagina HTML con `Content-Type: text/html` tramite `ctx.html(DashboardView.HTML)`
- **Rotte API REST (JSON / testo)**:
  - `GET /api/health` → restituisce `"OK"` (usato sia dal client JavaFX sia dall'healthcheck Docker)
  - `GET /api/river_levels?hours=24` → interroga SQLite e serializza in JSON tramite Jackson (`JavalinJackson` + `JavaTimeModule`) un `RiverResponse`
  - `GET /api/precipitation?hours=24` → interroga SQLite e serializza in JSON un `RainResponse`

### 2.2 Come è fatto il front-end (`DashboardView.java`)

La pagina web risiede interamente in [DashboardView.java](idrolog-server/src/main/java/org/example/idrolog/server/http/DashboardView.java) come **costante stringa Java** (`public static final String HTML = """ ... """`, usando i Java Text Blocks):

1. **Tutto in un solo documento HTML**: markup HTML, foglio di stile `<style>` e logica `<script>` stanno nella stessa stringa, che il compilatore Java inserisce direttamente nel bytecode `DashboardView.class` (quindi dentro il JAR).
2. **Unica dipendenza esterna**: carica `Chart.js 4.4.7` da CDN (`<script src="https://cdn.jsdelivr.net/npm/chart.js@4.4.7/dist/chart.umd.min.js">`), mentre la favicon è inline come SVG data-URI.
3. **Flusso di esecuzione nel browser**:
   - L'utente apre `http://<IP_SERVER>:7000/` → redirect a `/dashboard` → il server Java risponde con la stringa HTML.
   - All'evento `DOMContentLoaded`, il JavaScript nel browser inizializza il grafico Chart.js, chiama `refreshData()` e imposta un polling ogni 60 secondi (`setInterval(refreshData, 60000)`).
   - `refreshData()` esegue `fetch('/api/river_levels?hours=...')` e `fetch('/api/precipitation?hours=...')` usando URL relativi.
   - **Vantaggio chiave (Same-Origin)**: siccome la pagina HTML e le API provengono dallo stesso host e dalla stessa porta (`:7000`), non esiste alcun problema di **CORS** e non serve scrivere l'IP del server dentro il JavaScript.

> [!NOTE]
> **Disallineamento attuale nel codice di IdroLog:**
> Nel commit `23b2713` il server in [ApiServer.java](idrolog-server/src/main/java/org/example/idrolog/server/http/ApiServer.java) è stato aggiornato per restituire oggetti JSON `RiverResponse` (`{ "snapshots": [...], "alert": "...", "trend": "..." }`) e `RainResponse` (`{ "snapshots": [...], "total": ... }`) invece di semplici array JSON.
> Tuttavia, il JavaScript in [DashboardView.java](idrolog-server/src/main/java/org/example/idrolog/server/http/DashboardView.java) controlla ancora `Array.isArray(riverRes)` e `Array.isArray(rainRes)` (formato precedente). Di conseguenza il client JavaFX funziona col nuovo formato, mentre la pagina `/dashboard` riceve il JSON ma non popola i dati finché il JS non viene aggiornato per leggere `riverRes.snapshots`, `riverRes.alert`, `riverRes.trend` e `rainRes.total`.

---

## 3. Come funziona il sistema di container (Server vs Client)

### 3.1 Lato Server: containerizzato con Docker + Docker Compose

Solo `idrolog-server` gira in Docker. La catena completa è composta da 4 elementi:

1. **Creazione del Fat JAR (Maven Shade)** — [idrolog-server/pom.xml](idrolog-server/pom.xml)
   - `maven-shade-plugin` fonde in un unico file (`target/app-shaded.jar`) il codice di `idrolog-server`, `idrolog-core` e **tutte** le dipendenze (Javalin, Jetty, Jackson, SQLite JDBC, SLF4J).
   - Imposta `Main-Class: org.example.idrolog.server.ServerMain` nel `MANIFEST.MF`, rendendo il JAR eseguibile con un semplice `java -jar`.
   - Esclude firme crittografiche (`META-INF/*.SF|DSA|RSA`) e `module-info.class` per evitare conflitti durante l'unione dei JAR.

2. **Definizione dell'immagine** — [idrolog-server/Dockerfile](idrolog-server/Dockerfile)
   ```dockerfile
   FROM eclipse-temurin:25-jre-alpine
   WORKDIR /app
   COPY target/app-shaded.jar app.jar
   EXPOSE 7000
   CMD ["java", "-jar", "app.jar"]
   ```
   - Parte da `eclipse-temurin:25-jre-alpine`: un'immagine Alpine minimale con **solo il JRE 25** (senza `javac` né Maven, perché la compilazione è già stata fatta prima).
   - Imposta `/app` come directory di lavoro (`WORKDIR`).
   - Copia il Fat JAR dentro l'immagine come `/app/app.jar`.
   - Avvia `java -jar app.jar` come processo principale (PID 1) del container.

3. **Configurazione runtime del container** — [idrolog-server/docker-compose.yaml](idrolog-server/docker-compose.yaml)
   - **Port mapping** (`"7000:7000"`): espone la porta `7000` del container sulla porta `7000` dell'host.
   - **Volumi (Bind Mounts)**:
     - `../data:/data`: monta una cartella dell'host dentro `/data` nel container per la **persistenza del database SQLite** (`idrolog.db`), così i dati sopravvivono a `docker compose down` e alle ricostruzioni dell'immagine.
     - `./config.properties:/app/config.properties`: monta la configurazione dall'host dentro `/app/`. Permette di cambiare stazione o coordinate senza ricompilare il JAR né ricostruire l'immagine, ed evita di includere configurazioni nell'immagine Docker.
   - **Variabile d'ambiente** (`DB_PATH=/data/idrolog.db`): indica al codice Java dove aprire il file SQLite.
   - **Resilienza** (`restart: unless-stopped`): riavvia automaticamente il container in caso di crash o reboot dell'host.
   - **Healthcheck**: ogni 30 secondi Docker esegue `wget --spider -q http://localhost:7000/api/health` *all'interno* del container per verificare che Javalin risponda HTTP 200.

4. **Deploy automatizzato** — [deploy.sh](deploy.sh)
   - Compila il Fat JAR **sul PC locale** (`./mvnw clean package -pl idrolog-server -am`).
   - Copia via `scp` sul server remoto (host letto da `deploy.host` o estratto da `server.tailscale`): `app-shaded.jar`, `Dockerfile`, `docker-compose.yaml` e `config.properties`.
   - Via `ssh` rimuove eventuali vecchi container e lancia `docker compose up -d --build`, ricostruendo l'immagine con il nuovo JAR senza toccare `../data`.

### 3.2 Lato Client: nessun container

Sul lato client esistono **due client distinti**, e **nessuno dei due gira in un container**:

1. **Client Desktop JavaFX** ([idrolog-client/pom.xml](idrolog-client/pom.xml), [ClientMain.java](idrolog-client/src/main/java/org/example/idrolog/client/ClientMain.java)):
   - Viene impacchettato come Uber-JAR (`idrolog-client-1.0-SNAPSHOT.jar`) tramite `maven-shade-plugin`, ma eseguito direttamente sulla JVM locale dell'utente (`java -jar ...`).
   - **Perché non è containerizzato?** Un'applicazione GUI desktop JavaFX richiede accesso diretto al server grafico del sistema operativo (Wayland/X11/Windows/macOS) e alla GPU.
   - In [RemoteRepository.java](idrolog-client/src/main/java/org/example/idrolog/client/remote/RemoteRepository.java) legge `config.properties` nella stessa cartella del JAR, verifica `/api/health` prima su `server.tailscale` (timeout 2s) e in fallback su `server.local`, e aggiorna i dati via HTTP ogni 5 minuti ([DashboardController.java](idrolog-client/src/main/java/org/example/idrolog/client/ui/controller/DashboardController.java)).

2. **Client Web (Browser)**:
   - Qualsiasi browser (PC o smartphone) che apre `http://<IP_TAILSCALE_O_LOCALE>:7000/`.
   - Non richiede Java, né JAR, né Docker sul dispositivo client: scarica HTML+JS dal container server e interroga le sue API.

---

## 4. Come si relazionano il JAR e il container (e viceversa)

Il container è una **scatola isolata con sistema operativo minimale + JVM**, mentre il JAR è il **programma che gira dentro la scatola**. Le due entità comunicano attraverso **6 ponti ben precisi**:

| Direzione | Meccanismo | Lato Container (Docker) | Lato JAR (Java) |
| :--- | :--- | :--- | :--- |
| **Build → Immagine** | Inclusione codice | `COPY target/app-shaded.jar app.jar` nel [Dockerfile](idrolog-server/Dockerfile) | Il Fat JAR viene copiato nel filesystem dell'immagine (immutabile fino al prossimo `--build`) |
| **Container → JAR** | Avvio processo | `CMD ["java", "-jar", "app.jar"]` ([Dockerfile](idrolog-server/Dockerfile)) | Avvia `ServerMain.main()` come PID 1 |
| **Container → JAR** | Working dir & Config | `WORKDIR /app` + volume `./config.properties:/app/config.properties` | `Path.of(System.getProperty("user.dir"), "config.properties")` in [ServerMain.java](idrolog-server/src/main/java/org/example/idrolog/server/ServerMain.java) |
| **Container → JAR** | Variabili d'ambiente | `environment: DB_PATH=/data/idrolog.db` ([docker-compose.yaml](idrolog-server/docker-compose.yaml)) | `System.getenv().getOrDefault("DB_PATH", "data/idrolog.db")` in [ServerMain.java](idrolog-server/src/main/java/org/example/idrolog/server/ServerMain.java) |
| **JAR ↔ Host (via Container)** | Persistenza file | Volume `../data:/data` ([docker-compose.yaml](idrolog-server/docker-compose.yaml)) | `DriverManager.getConnection("jdbc:sqlite:" + dbPath)` in [DatabaseManager.java](idrolog-server/src/main/java/org/example/idrolog/server/db/DatabaseManager.java) legge/scrive su disco host |
| **Esterno ↔ JAR (via Container)** | Rete, Healthcheck & Log | `ports: "7000:7000"` + `healthcheck` su `localhost:7000/api/health` + NAT in uscita | Javalin ascolta su porta `7000` (inbound); i client API escono su Internet (outbound); `System.out`/`err` finiscono in `docker logs` |

### Ciclo di vita e aggiornamenti

- **Modifica al codice Java (o all'HTML in `DashboardView`)**: devi ricompilare il JAR (`./mvnw package`) **e** ricostruire l'immagine (`docker compose up -d --build`), perché `app.jar` è copiato *dentro* l'immagine.
- **Modifica solo a `config.properties`**: non serve ricompilare né fare build dell'immagine; essendo un bind mount, basta `docker compose restart`.
- **Arresto del container (`docker compose down`)**: Docker invia `SIGTERM` al processo `java` (PID 1). I dati in `/data/idrolog.db` restano salvi sull'host. In [ServerMain.java](idrolog-server/src/main/java/org/example/idrolog/server/ServerMain.java) al momento non c'è uno shutdown hook esplicito (`Runtime.getRuntime().addShutdownHook(...)`) per chiudere in modo ordinato `apiServer.stop()`, `collector.stop()` e SQLite: aggiungerlo è una buona pratica per evitare interruzioni brusche.

---

## 5. Guida generale: come esporre il front-end di QUALUNQUE programma Java sul web

Il metodo usato da IdroLog si applica a **qualsiasi programma Java** (un tool CLI, un gestionale, un bot, un sistema di monitoraggio, un simulatore, ecc.).

### L'idea chiave

Non stai "convertendo" una finestra Swing/JavaFX in HTML. Stai invece:

1. mantenendo la **logica del programma Java** separata dall'interfaccia;
2. integrando un **micro-server HTTP embedded** (come Javalin) dentro lo stesso JAR;
3. esponendo le funzionalità del programma come **API HTTP/JSON**;
4. facendo servire allo stesso JAR una **UI web (HTML + CSS + JS)** che chiama quelle API dal browser.

Il risultato è **un singolo `.jar` eseguibile** che, una volta avviato, rende il tuo programma utilizzabile da browser su qualsiasi dispositivo.

---

### Passo 1 — Separa la logica del programma dalla UI

La logica del programma deve vivere in classi normali, indipendenti da console (`Scanner`/`System.out`) o da Swing/JavaFX:

```java
public class MyAppService {
    public String elabora(String input) {
        return "Risultato per: " + input.toUpperCase();
    }
}
```

### Passo 2 — Aggiungi un server HTTP embedded nel `pom.xml`

Aggiungi Javalin, SLF4J e Jackson + `maven-shade-plugin` per produrre un Fat JAR eseguibile:

```xml
<dependencies>
    <dependency>
        <groupId>io.javalin</groupId>
        <artifactId>javalin</artifactId>
        <version>7.0.1</version>
    </dependency>
    <dependency>
        <groupId>org.slf4j</groupId>
        <artifactId>slf4j-simple</artifactId>
        <version>2.0.17</version>
    </dependency>
    <dependency>
        <groupId>com.fasterxml.jackson.core</groupId>
        <artifactId>jackson-databind</artifactId>
        <version>2.18.11</version>
    </dependency>
</dependencies>
```

Configura `maven-shade-plugin` come in [idrolog-server/pom.xml](idrolog-server/pom.xml) specificando la tua `<mainClass>` nel `ManifestResourceTransformer` ed escludendo `META-INF/*.SF`, `META-INF/*.DSA`, `META-INF/*.RSA` e `module-info.class`.

> **Alternativa senza dipendenze:** il JDK include `com.sun.net.httpserver.HttpServer`, ma Javalin elimina quasi tutto il boilerplate (routing, JSON, file statici, SSE, WebSocket) in pochissimi MB.

### Passo 3 — Scegli come impacchettare il front-end nel JAR

Esistono **3 livelli progressivi**, tutti basati sullo stesso principio (tutto distribuito dentro un unico JAR):

| Approccio | Come funziona | Quando usarlo |
| :--- | :--- | :--- |
| **A. Stringa HTML in Java** *(metodo esatto di IdroLog)* | `ctx.html(""" <!DOCTYPE html>... """)` | Pagine molto piccole, prototipi, una sola vista |
| **B. File statici in `src/main/resources/public/`** *(consigliato)* | Metti `index.html`, `style.css`, `app.js` in `src/main/resources/public/` e li servi con `config.staticFiles.add("/public")` | Quasi tutti i progetti: file HTML/CSS/JS separati con syntax highlighting, ma **comunque impacchettati dentro il JAR** |
| **C. SPA React / Vue / Svelte buildata** | Esegui `npm run build` e copi il contenuto di `dist/` in `src/main/resources/public/` prima di `mvn package` | Interfacce complesse, mantenendo il deploy a **singolo JAR** |

### Passo 4 — Collega front-end e codice Java (esempio minimo completo)

**Lato Java (`Main.java`)** — con approccio B (`src/main/resources/public/index.html`):

```java
import io.javalin.Javalin;
import java.util.Map;

public class Main {
    record Richiesta(String testo) {}
    record Risposta(String risultato) {}

    public static void main(String[] args) {
        MyAppService service = new MyAppService();
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "7000"));

        Javalin app = Javalin.create(config -> {
            // Serve automaticamente src/main/resources/public/index.html su "/"
            config.staticFiles.add("/public");

            // Endpoint healthcheck (utile per Docker)
            config.routes.get("/api/health", ctx -> ctx.result("OK"));

            // Endpoint GET: legge stato/dati dal tuo programma Java
            config.routes.get("/api/status", ctx ->
                ctx.json(Map.of("stato", "attivo"))
            );

            // Endpoint POST: esegue un'azione del tuo programma Java
            config.routes.post("/api/elabora", ctx -> {
                Richiesta req = ctx.bodyAsClass(Richiesta.class);
                String out = service.elabora(req.testo());
                ctx.json(new Risposta(out));
            });
        }).start(port);

        // Chiusura pulita quando Docker invia SIGTERM
        Runtime.getRuntime().addShutdownHook(new Thread(app::stop));
    }
}
```

**Lato Web (`src/main/resources/public/index.html`)**:

```html
<!DOCTYPE html>
<html lang="it">
<head>
  <meta charset="UTF-8">
  <title>La mia App Java</title>
</head>
<body>
  <h1>Interfaccia Web del mio JAR</h1>
  <input id="testo" placeholder="Scrivi qualcosa..." />
  <button onclick="invia()">Elabora</button>
  <pre id="output"></pre>

  <script>
    async function invia() {
      const testo = document.getElementById('testo').value;
      const res = await fetch('/api/elabora', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ testo })
      });
      const data = await res.json();
      document.getElementById('output').textContent = data.risultato;
    }
  </script>
</body>
</html>
```

> **Aggiornamenti live senza polling:** se il programma Java deve inviare eventi in tempo reale (es. log live, avanzamento di un task), Javalin supporta nativamente **Server-Sent Events (`config.routes.sse(...)`)** per push unidirezionali server → browser e **WebSocket (`config.routes.ws(...)`)** per comunicazione bidirezionale.

### Passo 5 — Compila il JAR e containerizzalo con Docker

1. Compila il Fat JAR:
   ```bash
   ./mvnw clean package
   ```
2. Crea un `Dockerfile`:
   ```dockerfile
   FROM eclipse-temurin:25-jre-alpine
   WORKDIR /app
   COPY target/app-shaded.jar app.jar
   EXPOSE 7000
   CMD ["java", "-jar", "app.jar"]
   ```
3. Crea un `docker-compose.yaml`:
   ```yaml
   services:
     mia-app:
       build: .
       ports:
         - "7000:7000"
       volumes:
         - ./data:/data
         - ./config.properties:/app/config.properties:ro
       environment:
         - PORT=7000
         - DATA_DIR=/data
       restart: unless-stopped
       healthcheck:
         test: ["CMD", "wget", "--spider", "-q", "http://localhost:7000/api/health"]
         interval: 30s
         timeout: 5s
         retries: 3
   ```
4. Avvia il container:
   ```bash
   docker compose up -d --build
   ```

### Passo 6 — Rete e sicurezza

Una volta che il container espone `7000:7000`:

- **Solo sulla tua macchina**: `http://localhost:7000`
- **In rete locale (LAN/Wi-Fi)**: `http://<IP_LOCALE_HOST>:7000`
- **Da ovunque in modo privato (approccio IdroLog con Tailscale)**: installi Tailscale sul server e sui tuoi dispositivi e accedi via `http://<IP_O_MAGICDNS_TAILSCALE>:7000`. Nessuna porta aperta sul router, traffico cifrato con WireGuard.
- **Pubblico su Internet**: **non** esporre mai direttamente HTTP in chiaro. Metti davanti un reverse proxy con HTTPS automatico (**Caddy**, **Nginx Proxy Manager**, **Traefik** o **Cloudflare Tunnel**) e aggiungi autenticazione se l'app gestisce azioni o dati privati.

---

### Accortezze fondamentali

1. **Concorrenza (Thread Safety)**: un server HTTP gestisce **più richieste in parallelo su thread diversi**. Ogni stato condiviso nel programma Java (mappe, liste, connessioni DB) deve essere thread-safe (`ConcurrentHashMap`, blocchi `synchronized`, o pool di connessioni).
2. **Persistenza via Env + Volumi**: non salvare mai file o database dentro `/app` senza un volume montato, altrimenti vanno persi alla ricreazione del container. Usa variabili d'ambiente (come `DB_PATH`) che puntano dentro `/data`.
3. **Separazione da GUI desktop**: se il progetto ha anche una GUI Swing/JavaFX, separa i moduli (`core` + `server` + `client`) come fa IdroLog, perché il container `jre-alpine` è headless (senza schermo).
4. **Un solo contratto API**: se servi sia una UI web sia un client desktop/mobile con le stesse API, ogni modifica al formato JSON sul server va riflessa su **tutti** i client.
