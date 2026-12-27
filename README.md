# v1 Internal Source (Public Archive)

A source antiga da **v1** acabou sendo vazada, então estou disponibilizando ela aqui publicamente de forma limpa e organizada como arquivo histórico.

Todo o sistema web (painel web, servidor de licenças, bot, autenticação, telemetria e camadas de proteção) foi removido. O projeto foi mantido funcional apenas como **client internal** para Minecraft 1.8.9, com o menu in-game em ImGui (`F8` ou `!gui` no chat).

---

## O que foi removido antes da publicação

- Painel web (`WebPanel`, `web.html`) e abertura automática de navegador no loader
- Backend de autenticação, bot, banco de dados e túnel (`server/`)
- Scripts de empacotamento, obfuscação e proteção (`tools/`)
- Telemetria, Discord Rich Presence, watermarks e verificações remotas

## Estrutura

- `client/` — Cliente Java 1.8.9 (módulos, hooks ASM/JVMTI, configurações/perfis locais e bridge do ClickGUI interno)
- `native/` — DLL nativa (`Dev1ceNative.dll`) com JVMTI, overlay streamproof e interface ImGui OpenGL2 (`GuiBridge.cpp`)
- `injector/` — Loader local (`Dev1ce.exe`) para injetar a DLL no processo do Minecraft 1.8.9

## Módulos incluídos

- **Combat:** Aim Assist, Auto Block, Auto Clicker, Auto Weapon, Backtrack, Hit Select, Sprint Reset, Velocity, Weapons
- **Utility:** Auto Tool, Bridge Assist, Click Sound, Right Clicker, Strafe Helper
- **Legit:** Anti Bot, Blink, Block Overlay, FPS Boost, Fullbright, Instant Stop, Keystrokes, No Hit Delay, No Jump Delay, Sprint, Teams
- **Render:** Anti Debuff, Block ESP, Combo Counter, Free Look, GUI, Hit Particles, Indicators, No Hurt Cam, Notifications, Player ESP, Skin Changer, Streamer Mode
- **Profiles:** Salvar, carregar, sobrescrever, deletar e vincular perfis locais em `~/.dev1ce/profiles`

## Como compilar (Windows x64)

### Requisitos

- JDK 17 (para rodar o Gradle / Unimined)
- CMake 3.15+ e Visual Studio com MSVC x64 (C++17)

### 1. Compilar os payloads Java

```powershell
cd client
.\gradlew.bat smokeCheck assemble
```

Isso gera e copia `dev1ce-named.jar`, `dev1ce-srg.jar` e `dev1ce-official.jar` para `native/payload/`.

### 2. Compilar a DLL nativa e o loader

Na raiz do repositório:

```powershell
cmake -S . -B build -A x64
cmake --build build --config Release
```

Os binários finais são gerados em `build/bin/Release/`:
- `Dev1ce.exe`
- `Dev1ceNative.dll` (já embute os 3 payloads se `native/payload/*.jar` existir na hora do configure; também aceita carregar os JARs soltos ao lado da DLL)

## Como usar

1. Abra o Minecraft 1.8.9.
2. Execute `Dev1ce.exe` (com `Dev1ceNative.dll` na mesma pasta).
3. Dentro do jogo, pressione **F8** (ou digite `!gui` no chat) para abrir/fechar o menu interno.
4. Para descarregar da sessão, use **Render -> Session -> Unload** no menu.

## Aviso

Projeto arquivado apenas para fins de transparência após o vazamento da v1, sem suporte ou manutenção ativa.
