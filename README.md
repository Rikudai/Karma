# Karma

Lista de tarefas em grupo com reputação, para Android. Design em
[docs/superpowers/specs](docs/superpowers/specs/2026-11-29-karma-design.md).

- `app/`: app Android (Kotlin, Compose). `supabase/`: banco e testes. `docs/`: design, planos e testes da IA.
- Versão de teste: `./gradlew :app:assemblePrevia`, APK em `app/build/outputs/apk/previa/`.
- Testes: `./gradlew :app:testDebugUnitTest` e, em `supabase/tests`, `npm ci && npm test`.
- Para instalar: baixe o APK da [última versão](https://github.com/Rikudai/Karma/releases/latest). Depois, o app avisa das novas.
- [Site e política de privacidade](https://rikudai.github.io/karma-site/). Novas contas entram só com Google.
- Ícones e fonte de terceiros: `docs/licencas`. As skills em `.claude/skills` e `.agents/skills` são de terceiros e mantêm as
  licenças dos autores.
