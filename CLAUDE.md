# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

**Plataforma Inteligente de Comunicação em Rede — Monitoramento Ambiental do Rio Tietê**
Academic project (APS — 5° Semestre) simulating a distributed monitoring system for environmental inspectors along the Tietê river. Inspectors connect as TCP clients, send field readings/alerts, and the server broadcasts them to all connected peers with full AES-256-CBC encryption. There is no build tool (Maven/Gradle) — everything is compiled with plain `javac`.

## Build Commands

### CLI version (no GUI dependency)

```bash
# Without SQLite persistence
javac DatabaseManager.java SecurityManager.java MonitorServer.java MonitorClient.java FileServer.java MulticastReceiver.java EmailAlertService.java

# With SQLite persistence (jar must be present)
javac -cp .:sqlite-jdbc-3.45.1.0.jar DatabaseManager.java SecurityManager.java MonitorServer.java MonitorClient.java FileServer.java MulticastReceiver.java EmailAlertService.java
```

### JavaFX GUI version

The system uses the **OpenJFX 11** package installed via `sudo apt install openjfx`. The JARs are at `/usr/share/java/`. No external SDK download is needed.

```bash
# Define classpath variable (run once per terminal session)
export JAVAFX_CP="/usr/share/java/javafx-controls.jar:/usr/share/java/javafx-graphics.jar:/usr/share/java/javafx-base.jar:/usr/share/java/javafx-fxml.jar"

# Compile server GUI (requires CLI classes already compiled)
javac -cp ".:sqlite-jdbc-3.45.1.0.jar:$JAVAFX_CP" MonitorServerGUI.java

# Compile client GUI
javac -cp ".:$JAVAFX_CP" MonitorClientGUI.java
```

## Running the System

Open separate terminals in the project directory (order matters):

```bash
# Define classpath variable (run once per terminal session)
export JAVAFX_CP="/usr/share/java/javafx-controls.jar:/usr/share/java/javafx-graphics.jar:/usr/share/java/javafx-base.jar:/usr/share/java/javafx-fxml.jar"

# 1. Server CLI (must start first)
java -cp .:sqlite-jdbc-3.45.1.0.jar MonitorServer

# 2. File server (optional)
java FileServer

# 3. One or more clients CLI (each in its own terminal)
java -cp .:sqlite-jdbc-3.45.1.0.jar MonitorClient

# GUI server
java -cp ".:sqlite-jdbc-3.45.1.0.jar:$JAVAFX_CP" MonitorServerGUI

# GUI client
java -cp ".:$JAVAFX_CP" MonitorClientGUI
```

## Architecture

The system has four independent process types that communicate over the network:

```
MonitorServer (TCP :5000)
  └── spawns TratadorCliente thread per connection
        ├── authenticates via SecurityManager (AES-256 handshake)
        ├── persists to DatabaseManager (SQLite)
        └── broadcasts encrypted messages to all peers

FileServer (TCP :5001)  ← independent process, receives file uploads

MulticastReceiver (UDP :6000, group 230.0.0.1)  ← standalone alert listener

MonitorClient / MonitorClientGUI
  ├── TCP connection to MonitorServer for messages
  ├── UDP join of multicast group for alerts
  └── separate TCP connection to FileServer for /arquivo uploads
```

### Key design decisions

- **All TCP messages are encrypted.** `SecurityManager.wrapEncrypted()` / `unwrapDecrypt()` must wrap every message sent over the wire. Sending plaintext will break the protocol.
- **Authentication handshake precedes all threads.** In `MonitorClient`, the AUTH exchange happens on the main thread before `receberMensagens` and `escutarMulticast` threads are started — this avoids a race condition on the shared `BufferedReader`.
- **`security.properties` must not be committed.** It holds the live AES key and plaintext passwords. `DatabaseManager` and `SecurityManager` both degrade gracefully when the file or the SQLite jar is absent.
- **`TratadorCliente` is defined in `MonitorServer.java`**, not in its own file. Compile `MonitorServer.java` to get both classes.
- **Log flush** happens every 10 messages or whenever a client disconnects (`salvarLog()` appends to `log_monitoramento.txt`).

### Network ports

| Port | Protocol | Purpose |
|------|----------|---------|
| 5000 | TCP | Main server ↔ clients |
| 5001 | TCP | FileServer uploads |
| 6000 | UDP multicast | Alert broadcast (group 230.0.0.1) |

### SQLite schema

Four tables in `monitoramento_tietê.db`: `mensagens`, `leituras` (pH/DBO/temperature readings), `alertas` (with `enviado_email` flag), and `sessoes` (login/logout audit log).

## Security Notes

- `security.properties` is listed as a file that **must not be versioned** — add it to `.gitignore`.
- The AES key must be exactly 32 UTF-8 bytes; `SecurityManager` validates this at static initialisation and warns if invalid.
- Passwords are stored as SHA-256(salt + password + "APS2026") — not plaintext, but the salt is the username.
