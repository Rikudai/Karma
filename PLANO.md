# Plano de ação: app Android nativo

Stack: Kotlin, Jetpack Compose, Material 3, Navigation 3, MVVM. Começar com um módulo só.
Padrão proposto: minSdk 26, targetSdk 36 (mínimo exigido pelo Google Play desde 31/08/2026; testar 37 antes de subir).
Projetos ficam em `C:\AndroidDev\<app>`; abrir o agente dentro de `C:\AndroidDev` para carregar as skills.

## Fase 0: ambiente
- [x] Android Studio, SDK 36/37, build-tools, emulador, Android CLI, Maestro, scrcpy
- [x] 24 skills em `.claude/skills` (Claude) e `.agents/skills` (Codex)
- [x] App de teste: build, testes unitários e lint aprovados
- [ ] Aparelho: celular com depuração USB OU emulador (exige hipervisor + reinício)
- [ ] Abrir o Android Studio uma vez e apontar para `%LOCALAPPDATA%\Android\Sdk`

## Fase 1: definição
- [ ] Problema, público, 3 a 5 funções da primeira versão, e o que fica de fora
- [ ] Offline ou online? Login? Dados pessoais? Permissões? Notificações? Monetização?
- [ ] Nome e application ID (não muda depois de publicado)
- Pronto quando: a primeira versão cabe em uma página com critérios de aceite.

## Fase 2: UI/UX
- [ ] Fluxo de telas e estados (carregando, vazio, erro, sem internet)
- [ ] Tema Material 3: cores, tipografia, claro/escuro
- [ ] Protótipo em Compose Previews, com fonte 200% e TalkBack
- Skills: ui-ux-pro-max (já instalada), compose-expert, adaptive, edge-to-edge, android-accessibility
- Pronto quando: você aprovar as telas num aparelho.

## Fase 3: fundação
- [ ] `android create empty-activity --name=<App> --application-id=<id> --output=C:\AndroidDev\<app>`
- [ ] Git e repositório privado; AGP e dependências atualizados
- [ ] Camadas UI > ViewModel > Repository; Room/DataStore e Ktor/Retrofit só se a Fase 1 pedir
- [ ] CI no GitHub Actions: assembleDebug, testDebugUnitTest, lintDebug
- Skills: android-cli, claude-android-ninja, navigation-3, agp-9-upgrade, android-coroutines, gradle-build-performance

## Fase 4: funcionalidades (uma por vez, ponta a ponta)
- [ ] Teste do ViewModel/Repository > implementação > tela > teste de UI > aparelho > commit
- Skills: test-driven-development, android-testing, testing-setup

## Fase 5: qualidade
- [ ] Unidade (JUnit, coroutines-test), UI (compose-ui-test), E2E dos fluxos principais (Maestro)
- [ ] Desempenho em release: R8, baseline profile, recomposição, ANR
- [ ] Segurança: intents, permissões, nenhum segredo no APK
- Skills: auditing-compose-performance, jetpack-compose-performance, debugging-recompositions, diagnosing-compose-stability, optimizing-lazy-layouts, generating-baseline-profiles, r8-analyzer, anr-audit-and-fix, android-profiler, android-intent-security, android-permissions-security

## Fase 6: publicação
- [ ] Conta de desenvolvedor e verificação de identidade (vale no Brasil desde 30/09/2026 para instalações por lojas participantes)
- [ ] Chave de assinatura com backup fora do Git; AAB; política de privacidade; Data safety
- [ ] Teste interno > teste fechado (conferir exigência da conta) > produção gradual
- Skill: play-policy-insights

## Origem das skills (commits auditados em 2026-11-29)
- android/skills 7f7b217 (Google, 13) · aldefy/compose-skill 6e838c0 (1)
- Drjacky/claude-android-ninja 5d40f86 (1) · new-silvermoon/awesome-android-agent-skills 82900ea (4)
- skydoves/compose-performance-skills 1b32f81 (5)
- Auditoria: busca por padrões perigosos, não leitura linha a linha. As do Google têm prioridade em conflitos; versões de biblioteca citadas pelas comunitárias devem ser conferidas.
