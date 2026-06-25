# APS 2026 - Monitoramento Ambiental do Rio Tiete

Projeto Java de comunicacao em rede para monitoramento ambiental com servidor TCP, clientes CLI/GUI, alertas multicast UDP, transferencia de arquivos e persistencia SQLite.

## Componentes

- `MonitorServer.java`: servidor principal via TCP com autenticacao e broadcast criptografado.
- `MonitorClient.java`: cliente de linha de comando para inspetores.
- `MonitorServerGUI.java`: painel JavaFX com dashboard e historico em tempo real.
- `MonitorClientGUI.java`: cliente JavaFX com chat, relatorios e envio de arquivos.
- `FileServer.java`: servidor dedicado ao recebimento de arquivos.
- `MulticastReceiver.java`: receptor independente para testes de alertas UDP.
- `DatabaseManager.java`: persistencia SQLite.
- `SecurityManager.java`: autenticacao e criptografia AES-256-CBC.

## Requisitos

- Java 17+
- SQLite JDBC (`sqlite-jdbc-3.45.1.0.jar`)
- Para as GUIs: OpenJFX 11+

## Seguranca e configuracao

- O arquivo `security.properties` nao deve ser publicado.
- Use `security.properties.example` como base para criar um arquivo local.
- Alternativamente, defina a variavel de ambiente `APS_AES_KEY` com 32 bytes.
- Depois da autenticacao, o servidor aceita apenas mensagens no formato criptografado do projeto.

## Compilacao CLI

```bash
javac -cp .:sqlite-jdbc-3.45.1.0.jar DatabaseManager.java SecurityManager.java MonitorServer.java MonitorClient.java FileServer.java MulticastReceiver.java EmailAlertService.java
```

## Execucao CLI

```bash
java -cp .:sqlite-jdbc-3.45.1.0.jar MonitorServer
java FileServer
java -cp .:sqlite-jdbc-3.45.1.0.jar MonitorClient
```

## Compilacao GUI

```bash
export JAVAFX_CP="/usr/share/java/javafx-controls.jar:/usr/share/java/javafx-graphics.jar:/usr/share/java/javafx-base.jar:/usr/share/java/javafx-fxml.jar"
javac -cp ".:sqlite-jdbc-3.45.1.0.jar:$JAVAFX_CP" MonitorServerGUI.java
javac -cp ".:$JAVAFX_CP" MonitorClientGUI.java
```

## Execucao GUI

```bash
java -cp ".:sqlite-jdbc-3.45.1.0.jar:$JAVAFX_CP" MonitorServerGUI
java -cp ".:$JAVAFX_CP" MonitorClientGUI
```

## Melhorias aplicadas

- Persistencia ajustada para operacoes seguras em ambiente multithread com SQLite.
- Rejeicao de mensagens nao criptografadas apos o login.
- Bloqueio de login duplicado para o mesmo usuario.
- Exportacao CSV com escape de campos.
- Encerramento correto do listener multicast no cliente GUI.
- `.gitignore` e template de configuracao adicionados para publicacao no GitHub.
