# Karma

Lista de tarefas em grupo com reputação, para Android. Design em
[docs/superpowers/specs](docs/superpowers/specs/2026-11-29-karma-design.md).

- `app/`: app Android (Kotlin, Compose). `supabase/`: banco e testes. `docs/`: design, planos e testes da IA.
- Versão de teste: `./gradlew :app:assemblePrevia`, APK em `app/build/outputs/apk/previa/`.
- Testes: `./gradlew :app:testDebugUnitTest` e, em `supabase/tests`, `npm ci && npm test`.
- O build `release` ainda não tem login: depende do Google (plano 6).
