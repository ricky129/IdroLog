# Piano di Migrazione: Convertire IdroLog a Vaadin Flow

Questo documento definisce il piano tecnico per migrare **IdroLog** dall'attuale architettura a doppia UI (**Javalin + HTML/JS inline** sul server e **JavaFX 25** sul client) a una **singola interfaccia scritta al 100% in Java con Vaadin Flow**, eseguibile sia nel browser sia come applicazione desktop/mobile installabile tramite **PWA**.

---

## 1. Obiettivo e architettura target

### Situazione attuale vs Target

Oggi IdroLog mantiene due front-end distinti:
1. `idrolog-server`: server HTTP **Javalin 7** con API JSON (`/api/*`) e pagina web inline dentro `DashboardView.java` (attualmente disallineata rispetto ai nuovi record `RiverResponse` e `RainResponse`, come documentato in [WEB_AND_DOCKER_GUIDE.md](WEB_AND_DOCKER_GUIDE.md)).
2. `idrolog-client`: applicazione desktop **JavaFX 25** che interroga `/api/*` via HTTP e replica la stessa dashboard.

Con **Vaadin Flow** eliminiamo la duplicazione: la UI viene scritta **una sola volta in Java** dentro `idrolog-server`, legge direttamente il layer di servizio Java (nessun disallineamento JSON) e rimane installabile come finestra desktop tramite `@PWA`. Gli endpoint `/api/*` possono comunque restare attivi come `@RestController` Spring per l'healthcheck Docker, script esterni o retrocompatibilità durante la transizione.

```mermaid
flowchart TD
    subgraph PRIMA["Prima (Doppia UI)"]
        EXT1["API esterne"] --> COL1["DataCollectorService"]
        COL1 --> DB1["SQLite"]
        JAV["Javalin 7 (:7000)"] --> DB1
        JAV -->|"HTML inline"| WEB1["Browser (Chart.js)"]
        JAV -->|"JSON /api/*"| FX["idrolog-client (JavaFX 25)"]
    end

    subgraph DOPO["Dopo (Vaadin Flow - UI Unica)"]
        EXT2["API esterne"] --> COL2["DataCollectorService (@Scheduled)"]
        COL2 --> DB2["SQLite (WAL + DataSource)"]
        SRV["HydroService (@Service)"] --> DB2
        VUI["DashboardView (@Route Vaadin Flow)"] --> SRV
        REST["ApiController (@RestController /api/*)"] --> SRV
        VUI -->|"Browser + @PWA Desktop/Mobile"| USR["Utente (Web & Desktop)"]
        REST -->|"Healthcheck Docker / API"| OPS["Docker / Script"]
    end
```

### Compatibilità dello stack target

| Componente | Versione target | Note |
| :--- | :--- | :--- |
| **Java** | **Java 25** (già in `pom.xml`) | Vaadin 25 richiede Java 21+ ed è pienamente compatibile con Java 25. |
| **Vaadin Flow** | **Vaadin 25.x** | Rimuove il vecchio profilo Maven manuale `-Pproduction`; `mvn package` produce direttamente l'artefatto pronto per la produzione. `vaadin-dev` è separato come dipendenza `<optional>true</optional>`. |
| **Spring Boot** | **Spring Boot 4.x** (Spring Framework 7) | Stack ufficiale di Vaadin 25; sostituisce Javalin + `maven-shade-plugin` con `spring-boot-maven-plugin`. |
| **SQLite** | `org.xerial:sqlite-jdbc:3.51.2.0` | Già presente; va configurato per accessi concorrenti sicuri (WAL + `busy_timeout`). |
| **Grafici** | **Chart.js 4.4.7** (wrapper Flow custom) | 100% open-source (MIT). Evita la licenza commerciale di *Vaadin Charts*. |

---

## 2. Impatto sui moduli Maven e sui file esistenti

| Modulo / File | Azione | Dettaglio |
| :--- | :--- | :--- |
| `idrolog-core/**` | **Mantieni invariato** | `WeatherSnapshot`, `RiverResponse`, `RainResponse`, `AlertLevel`, `Trend` restano i modelli di dominio condivisi. |
| `pom.xml` (root) | **Modifica** | Aggiungi BOM/proprietà per Spring Boot 4.x e Vaadin 25.x; mantieni Java 25. |
| `idrolog-server/pom.xml` | **Sostituisci plugin/dipendenze** | Via `javalin`, `slf4j-simple` e `maven-shade-plugin`; dentro `spring-boot-starter-web`, `vaadin-spring-boot-starter`, `vaadin-dev` (opzionale), `vaadin-maven-plugin` e `spring-boot-maven-plugin`. |
| `ServerMain.java` | **Sostituisci** | Diventa `IdrologApplication.java` (`@SpringBootApplication`, `@EnableScheduling`, `AppShellConfigurator` con `@PWA` e `@Push`). |
| `ApiOneClient.java`, `ApiTwoClient.java`, `DataProcessor.java` | **Mantieni invariati** | Riutilizzati come bean Spring (`@Bean` / utility statica). |
| `DatabaseManager.java`, `SnapshotsRepository.java` | **Adatta (concorrenza)** | Passa da una singola `Connection` raw condivisa a un accesso thread-safe (`DataSource` / connessioni sicure + `busy_timeout`). |
| `DataCollectorService.java` | **Adatta** | Trasforma in `@Service` con `@Scheduled` e chiusura pulita gestita da Spring. |
| *(nuovo)* `HydroService.java` | **Crea** | `@Service` condiviso tra UI Vaadin e `ApiController` per calcolare `RiverResponse` e `RainResponse`. |
| `ApiServer.java` | **Sostituisci** | Diventa `ApiController.java` (`@RestController`) per `/api/health`, `/api/river_levels`, `/api/precipitation`. |
| `DashboardView.java` | **Riscrivi** | Da costante `String HTML` a vista Vaadin Flow `@Route("")` in 100% Java. |
| *(nuovo)* `RiverLevelChart.java` + `river-chart.js` | **Crea** | Componente Vaadin Flow riutilizzabile che wrappa Chart.js 4.4.7 tramite `@NpmPackage` + `@JsModule`. |
| `idrolog-server/Dockerfile`, `docker-compose.yaml`, `deploy.sh` | **Adatta** | Aggiorna il nome del JAR (`app.jar` invece di `app-shaded.jar`) e lo `start_period` dell'healthcheck. |
| `idrolog-client/**` | **Depreca / rimuovi (opzionale)** | Può restare funzionante durante la transizione grazie ad `ApiController`, poi essere rimosso una volta validata la PWA. |

---

## 3. Fasi operative dettagliate

### Fase 1 — Dipendenze e build Maven (`pom.xml`, `idrolog-server/pom.xml`)

1. Nel `pom.xml` root (o in `dependencyManagement` di `idrolog-server/pom.xml`), importa i BOM:
   - `org.springframework.boot:spring-boot-dependencies` (`4.x`, `scope=import`, `type=pom`)
   - `com.vaadin:vaadin-bom` (`25.x`, `scope=import`, `type=pom`)
2. In `idrolog-server/pom.xml`:
   - **Rimuovi**: `io.javalin:javalin`, `org.slf4j:slf4j-simple` (Spring Boot include già Logback/SLF4J) e `maven-shade-plugin`.
   - **Aggiungi**:
     - `org.springframework.boot:spring-boot-starter-web`
     - `com.vaadin:vaadin-spring-boot-starter`
     - `com.vaadin:vaadin-dev` con `<optional>true</optional>` (strumenti dev/hot-reload esclusi automaticamente dal pacchetto finale)
     - `org.springframework.boot:spring-boot-starter-jdbc` (se scegli `JdbcClient` / `DataSource` nella Fase 3)
   - **Configura i plugin di build**:
     - `com.vaadin:vaadin-maven-plugin` con gli execution goal `prepare-frontend` e `build-frontend` (in Vaadin 25 il bundle frontend di produzione viene generato direttamente durante `package` senza profili aggiuntivi).
     - `org.springframework.boot:spring-boot-maven-plugin` con goal `repackage` e `<finalName>app</finalName>`, così il Fat JAR eseguibile sarà sempre `idrolog-server/target/app.jar`.

---

### Fase 2 — Bootstrap Spring Boot, configurazione e PWA

1. Crea `idrolog-server/src/main/resources/application.properties`:
   ```properties
   server.port=7000
   idrolog.db-path=${DB_PATH:data/idrolog.db}
   spring.config.import=optional:file:./config.properties
   ```
   In questo modo il bind mount Docker `./config.properties:/app/config.properties` e la variabile d'ambiente `DB_PATH=/data/idrolog.db` continuano a funzionare senza cambiare alcuna convenzione operativa.
2. Crea una classe `@ConfigurationProperties` (o `@Configuration` `IdrologConfig`) che legge e valida all'avvio:
   - `station.id` → istanzia il bean `ApiOneClient`
   - `station.latitude`, `station.longitude` → istanzia il bean `ApiTwoClient`
   Se una proprietà obbligatoria manca, l'applicazione fallisce subito in avvio con un messaggio chiaro (esattamente come fa oggi `ServerMain.java`).
3. Sostituisci `ServerMain.java` con `IdrologApplication.java`:
   ```java
   @SpringBootApplication
   @EnableScheduling
   @PWA(name = "IdroLog", shortName = "IdroLog", description = "Monitoraggio livello idrometrico e precipitazioni")
   @Push // opzionale: abilita aggiornamenti server -> browser in tempo reale
   public class IdrologApplication implements AppShellConfigurator {
       public static void main(String[] args) {
           SpringApplication.run(IdrologApplication.class, args);
       }
   }
   ```

---

### Fase 3 — Concorrenza SQLite (`DatabaseManager.java`, `SnapshotsRepository.java`)

> [!WARNING]
> **Punto critico da non saltare:** oggi `DatabaseManager` mantiene un'unica `java.sql.Connection` condivisa (`private final Connection connection;`). Con Vaadin Flow più sessioni browser e i task `@Scheduled` interrogano e scrivono SQLite in parallelo su thread diversi: condividere una singola `Connection` JDBC non sincronizzata può causare eccezioni `SQLITE_BUSY` o corruzione dello stato degli statement.

Interventi previsti:
1. Mantieni `JournalMode.WAL` e `TempStore.MEMORY`, aggiungendo un `busy_timeout` (es. `5000 ms`) nella configurazione `SQLiteConfig`.
2. Scegli una delle due strategie sicure:
   - **Opzione A (Consigliata — Spring `DataSource` + `JdbcClient`):** configura un `SQLiteDataSource` (o HikariCP con pool piccolo, es. `maximumPoolSize=1` per le scritture o connessioni leggere per operazione) e lascia gestire a Spring apertura/chiusura delle connessioni e degli statement.
   - **Opzione B (Minimo impatto sul codice esistente):** mantieni `SnapshotsRepository`, ma apri una connessione per operazione da un `SQLiteDataSource` configurato con WAL + `busy_timeout` (evitando una singola `Connection` singleton) e sincronizza solo le scritture se necessario.
3. Assicurati che `initSchema()` venga eseguito una sola volta all'avvio (`@PostConstruct` o `ApplicationRunner`).

---

### Fase 4 — Layer di servizio condiviso e Scheduler

1. Crea `HydroService` (`@Service`) in `org.example.idrolog.server.service`:
   - `RiverResponse getRiver(int hours)`: legge da `SnapshotsRepository`, calcola `DataProcessor.alertFor(snapshots)` e `DataProcessor.trendOf(snapshots)` e restituisce `RiverResponse`.
   - `RainResponse getRain(int hours)`: legge da `SnapshotsRepository`, calcola `DataProcessor.totalRain(snapshots)` e restituisce `RainResponse`.
   - Sia `DashboardView` (Vaadin) sia `ApiController` (REST) chiamano esclusivamente `HydroService`: **impossibile avere di nuovo disallineamenti tra backend e UI**.
2. Converti `DataCollectorService` in `@Service`:
   - Rimuovi il `ScheduledExecutorService` manuale e usa:
     - `@Scheduled(fixedRate = 15, timeUnit = TimeUnit.MINUTES)` per `collectOne()`
     - `@Scheduled(fixedRate = 60, timeUnit = TimeUnit.MINUTES)` per `collectTwo()`
   - Spring gestirà automaticamente lo shutdown ordinato quando Docker invia `SIGTERM`.
3. **Aggiornamento automatico della UI** (scegliere un meccanismo):
   - **Polling (`UI.setPollInterval(60_000)`):** semplicissimo, zero WebSocket aperti, carico trascurabile per una dashboard personale.
   - **Server Push (`@Push` + `DataUpdateBroadcaster`):** quando `DataCollectorService` salva un nuovo campione, notifica un listener registrato dalle viste attive che aggiornano i componenti dentro `ui.access(() -> refreshData())`. Aggiornamento istantaneo appena il dato entra nel DB.

---

### Fase 5 — Endpoint REST compatibili (`ApiController.java`)

Sostituisci `ApiServer.java` con un `@RestController` Spring che espone esattamente le stesse rotte di oggi:
- `GET /api/health` → restituisce `"OK"` (mantiene invariato l'healthcheck di `docker-compose.yaml`).
- `GET /api/river_levels?hours=24` → delega a `hydroService.getRiver(hours)`.
- `GET /api/precipitation?hours=24` → delega a `hydroService.getRain(hours)`.

> **Nota sul routing:** Vaadin gestisce `/` e le sue `@Route` senza confliggere con `/api/**`. Rimuovi `ApiServer.java` e la vecchia costante `DashboardView.java` HTML.

---

### Fase 6 — UI Vaadin Flow in 100% Java (`DashboardView.java` + `RiverLevelChart.java`)

#### 6.1 Mappatura da JavaFX (`DashboardController.java`) a Vaadin Flow

| Elemento attuale in `DashboardController.java` | Equivalente Vaadin Flow | Comportamento |
| :--- | :--- | :--- |
| `ComboBox<Integer>` (`1, 2, 6, 12, 24, 48` → `Xh`) | `Select<Integer>` con `setItemLabelGenerator(h -> h + "h")` | Default `6`; `addValueChangeListener` ricarica i dati da `HydroService`. |
| `currentLevelLabel` (`"%.2f m"`) + colore dinamico | `Span` / `H2` con stile dinamico | `#fb3640` (`RED`), `#f5a623` (`ORANGE`), `#247ba0` (`NORMAL`). |
| `statusLabel` (`Allerta Rossa/Arancione/Normale`) | Badge `Span` (`theme="badge ..."`) + icona `Trend` | Mostra sia `AlertLevel` sia `Trend` (`RISING` ↑, `FALLING` ↓, `STEADY` →). |
| `lastUpdateLabel` | `Span` | Timestamp formattato in `Europe/Rome` (`last.getLocalTime()`). |
| Card precipitazioni (`precipitationTitleLabel`, `precipitationLabel`, `precipitationStatusLabel`) | `Div` / `VerticalLayout` card | `"Precipitazioni " + hours + "h"`, `"%.1f mm"`, `"Sensore attivo"` / `"Nessun dato"`. |
| `LineChart<String, Number>` | `RiverLevelChart` (custom Component su Chart.js 4.4.7) | Stesso grafico interattivo, responsive su desktop e mobile. |

#### 6.2 Grafico gratuito e open-source con Chart.js (senza Vaadin Charts)

> [!IMPORTANT]
> Il componente ufficiale **Vaadin Charts** è commerciale (richiede licenza a pagamento in produzione). Per mantenere IdroLog 100% gratuito e open-source, creiamo un componente Flow leggero che incapsula **Chart.js 4.4.7** (già usato dal progetto).

**Lato Java (`RiverLevelChart.java`):**
```java
@Tag("canvas")
@NpmPackage(value = "chart.js", version = "4.4.7")
@JsModule("./components/river-chart.js")
public class RiverLevelChart extends Component {

    public RiverLevelChart() {
        getElement().getStyle().set("width", "100%").set("max-height", "360px");
    }

    public void update(List<String> labels, List<Double> values, double yMax) {
        getElement().executeJs(
            "window.renderRiverChart($0, $1, $2, $3)",
            getElement(),
            labels,
            values,
            yMax
        );
    }
}
```

**Lato JS (`idrolog-server/src/main/frontend/components/river-chart.js`):**
- Importa `Chart` da `chart.js/auto`.
- Crea o aggiorna l'istanza `Chart` legata al `<canvas>` ricevuto.
- Replica la logica di `DashboardController`:
  - Scala Y dinamica: parte da `1.5 m` e raddoppia (`upper *= 2`) finché `upper < max`.
  - Linee di riferimento orizzontali per le soglie di `DataProcessor`: **Arancione (`2.0 m`)** e **Rossa (`3.0 m`)**.
  - Etichette X filtrate per finestre ampie (`24h` ogni 30 min, `48h` ogni 60 min).

In questo modo tutta la pagina `DashboardView.java` rimane **puro codice Java tipizzato**, e il bridge JS è confinato in un singolo file di ~40 righe che non va quasi mai toccato.

#### 6.3 Sostituzione del client desktop tramite `@PWA`

Con `@PWA` attivo su `IdrologApplication`:
- Aprendo `http://<IP_SERVER>:7000/` su Chrome, Chromium, Brave o Edge (Linux, Windows, macOS) compare il pulsante **"Installa IdroLog"**.
- L'app si apre in una **finestra desktop autonoma** senza barra degli indirizzi, con la propria icona nel launcher/dock — identica all'esperienza di `idrolog-client`, ma senza dover distribuire alcun JAR né JVM sul PC dell'utente.
- Su Android/iOS è ugualmente aggiungibile alla schermata Home.

---

### Fase 7 — Docker, Build Frontend e Deploy

#### Dove avviene il build frontend di Vaadin
Durante `./mvnw clean package -pl idrolog-server -am` (sulla macchina di sviluppo, esattamente come fa oggi `deploy.sh`), `vaadin-maven-plugin` compila i moduli npm (`Chart.js`, Lit/Vaadin web components) con **Vite** e li impacchetta come risorse statiche **dentro `target/app.jar`**.
- **Sulla macchina di build**: serve Node.js/npm (se non installato, Vaadin può scaricarlo automaticamente in `~/.vaadin`).
- **Nel container runtime Docker**: **non serve Node.js né Maven** — resta l'immagine leggera `eclipse-temurin:25-jre-alpine` con solo il JRE 25.

#### Aggiornamenti ai file di deploy

1. **`idrolog-server/Dockerfile`**:
   ```dockerfile
   FROM eclipse-temurin:25-jre-alpine
   WORKDIR /app
   COPY target/app.jar app.jar
   EXPOSE 7000
   CMD ["java", "-jar", "app.jar"]
   ```
2. **`idrolog-server/docker-compose.yaml`**:
   - Mantieni invariati `ports: "7000:7000"`, `volumes` (`../data:/data` e `./config.properties:/app/config.properties`), `environment: DB_PATH=/data/idrolog.db` e `healthcheck` su `http://localhost:7000/api/health`.
   - Porta `start_period` da `10s` a `25s` (Spring Boot + Vaadin impiega qualche secondo in più all'avvio rispetto a Javalin).
3. **`deploy.sh`**:
   - Aggiorna la riga `scp` da `idrolog-server/target/app-shaded.jar` a `idrolog-server/target/app.jar`.

---

### Fase 8 — Piano di verifica e criteri di completamento

1. **Test unitari**:
   ```bash
   ./mvnw test
   ```
   Verifica `DataProcessor`, `HydroService` (con DB SQLite temporaneo in memoria/tmp) e la validazione di `IdrologConfig`.
2. **Avvio locale in sviluppo**:
   ```bash
   ./mvnw -pl idrolog-server spring-boot:run
   ```
   - Apri `http://localhost:7000/` → la dashboard carica i dati da SQLite, mostra livello attuale, badge allerta, trend, precipitazioni e grafico Chart.js.
   - Cambia il selettore `1h / 2h / 6h / 12h / 24h / 48h` → il grafico e il totale precipitazioni si aggiornano senza errori in console browser.
   - Verifica `curl http://localhost:7000/api/health` → `OK`.
   - Verifica `curl "http://localhost:7000/api/river_levels?hours=6"` e `/api/precipitation?hours=6` → JSON conforme a `RiverResponse` e `RainResponse`.
3. **Build di produzione e Docker**:
   ```bash
   ./mvnw clean package -pl idrolog-server -am
   cd idrolog-server && docker compose up -d --build
   docker ps # verifica stato (healthy)
   ```
4. **Test PWA & Persistenza**:
   - Installa la PWA dal browser e verifica l'apertura come finestra desktop.
   - Riavvia il container (`docker compose restart`) e verifica che i dati in `../data/idrolog.db` persistano e non ci siano errori `SQLITE_BUSY` nei log (`docker logs idrolog-server`).
5. **Pulizia finale (opzionale)**:
   - Una volta confermato che la PWA sostituisce completamente il client desktop, rimuovi `<module>idrolog-client</module>` dal `pom.xml` root e la cartella `idrolog-client/`.

---

## 4. Rischi, compromessi e trappole note

| Rischio / Compromesso | Impatto | Mitigazione |
| :--- | :--- | :--- |
| **Consumo RAM più alto** | Spring Boot + Vaadin usa ~180–280 MB di RAM contro ~60–90 MB di Javalin. | Se il server ha poca RAM (es. Raspberry Pi / VPS 512 MB), imposta `-Xmx192m` o `-XX:MaxRAMPercentage=60.0` nel `Dockerfile`. |
| **Licenza Vaadin Charts** | Il componente ufficiale `Charts` è commerciale. | Usa il wrapper custom su **Chart.js 4.4.7** descritto in Fase 6.2 (MIT, gratuito). |
| **Concorrenza SQLite (`SQLITE_BUSY`)** | Più sessioni Vaadin + scheduler accedono allo stesso file DB. | Abilita `WAL` + `busy_timeout=5000` ed elimina la singola `Connection` singleton in `DatabaseManager`. |
| **Prima build frontend più lenta** | `vaadin-maven-plugin` installa `chart.js` e genera il bundle Vite. | Solo la prima build o al cambio dipendenze frontend; `node_modules` resta in cache sulla macchina di build. |
| **Percorso `config.properties`** | In locale si può lanciare dalla root del repo, in Docker da `/app`. | Usa `spring.config.import=optional:file:./config.properties,optional:file:../config.properties` oppure una variabile d'ambiente dedicata. |
