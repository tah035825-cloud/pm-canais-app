# StreamBox TV (Android TV / TV Box)

Aplicativo Android Nativo em **Kotlin + Jetpack Compose + Media3 (ExoPlayer)** projetado para rodar listas **M3U8** e contas **Xtream Codes** de forma fluida em **Android TV** e **TV Box** com suporte a controle remoto (D-Pad).

## Recursos incluídos no MVP
- **Login Xtream Codes** (URL do servidor, usuário e senha) com sincronização de Canais ao Vivo, Filmes e Séries.
- **Listas M3U / M3U8** (via URL) com parser streaming leve fora da thread principal.
- **Guia de Programação (EPG / XMLTV)** exibido no overlay do player.
- **Múltiplos perfis / listas salvas** com banco local **Room**.
- **Favoritos e busca rápida** por nome ou categoria.
- **Controle parental com PIN de 4 dígitos** (padrão inicial: `0000`).
- **Player Media3 ExoPlayer otimizado** com 3 perfis de buffer configuráveis:
  - *Zapping Rápido* (baixa latência)
  - *Equilibrado* (padrão)
  - *Anti-Travamento* (buffer maior para redes instáveis)
- **Zapping por controle remoto**: use `▲ / ▼` ou `CH+ / CH-` para trocar de canal dentro do player.

## Estrutura do projeto
- `app/src/main/java/com/streambox/tv/data/local/` — Entidades Room, DAOs, `AppDatabase` e `ParentalPreferences`.
- `app/src/main/java/com/streambox/tv/data/parser/` — `M3uParser` e `XmltvParser`.
- `app/src/main/java/com/streambox/tv/data/remote/` — `XtreamApiService` (Retrofit/OkHttp) e modelos Gson.
- `app/src/main/java/com/streambox/tv/data/IptvRepository.kt` — Sincronização unificada.
- `app/src/main/java/com/streambox/tv/player/PlayerFactory.kt` — Configuração otimizada do Media3 ExoPlayer.
- `app/src/main/java/com/streambox/tv/ui/` — `MainViewModel`, tema escuro para TV e `VideoPlayerScreen`.
- `app/src/main/java/com/streambox/tv/MainActivity.kt` — Telas de Ao Vivo, Filmes, Séries, Favoritos, Perfis/Listas e Configurações.

## Como gerar o APK
1. Abra a pasta `StreamBoxTV` no **Android Studio** (JDK 17+ / Android SDK 34).
2. Aguarde a sincronização do Gradle.
3. No menu, clique em **Build > Build Bundle(s) / APK(s) > Build APK(s)** (ou via terminal: `gradle assembleDebug`).
4. O arquivo `.apk` será gerado em `app/build/outputs/apk/debug/app-debug.apk`.
