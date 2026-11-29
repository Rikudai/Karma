# Supabase do Karma

- Projeto `karma`, referência `qsjrvbwmveeivnequmxj`, organização PurpleLuna, São Paulo, plano grátis.
- Migrações em `supabase/migrations`, aplicadas em ordem. Nenhum segredo fica neste repositório.
- Testes locais, sem Docker: `cd supabase/tests && npm ci && npm test` (Postgres 17 real e descartável).

## Estado em 2026-11-29

Aplicadas: 1 a 3. Faltam: 4 a 9. O Supabase pede confirmação de uma pessoa para SQL que contém comandos
de exclusão, e o modo automático não consegue responder. Por isso o restante é feito em terminal interativo.

## Publicar o restante

Na pasta do projeto, em um terminal: `claude "Siga a seção Roteiro de docs/supabase.md"`

### Roteiro

1. Com `list_migrations` no projeto `qsjrvbwmveeivnequmxj`, confira que só as migrações 1 a 3 existem. Se não
   for isso, pare e avise.
2. Para cada arquivo de `supabase/migrations` de 4 a 9, em ordem: leia o arquivo e chame `apply_migration` com
   `name` igual ao nome do arquivo sem `.sql` e `query` igual ao conteúdo, caractere por caractere. A pessoa
   confirma na tela. Só siga se o resultado for `{"success":true}`. Com erro ou cancelamento, pare e avise.
3. Rode `supabase/tests/fingerprint.sql` com `execute_sql` e compare com a tabela abaixo. `n` e `md5` iguais
   provam que o publicado é o testado. Diferença em `acessos` ou `execucao` é problema de segurança: avise.
4. Rode `get_advisors` (security). Os únicos avisos esperados são `rls_enabled_no_policy`, nível INFO, em
   `private.invite_quota`, `public.device_tokens` e `public.schedule_runs`, que o cliente não lê de propósito.
5. Dois minutos depois: `select status, return_message from cron.job_run_details order by start_time desc limit 3`
   deve mostrar `succeeded`.
6. Relate o resultado. Não crie usuários, não altere nada além disso.

| kind | n | md5 |
|---|---|---|
| acessos | 13 | `63ba453f33eae34080b79b3b3269b532` |
| colunas | 129 | `3efc2edc9bbbb494a8f9cce63e76a417` |
| execucao | 46 | `701818c28ffbb64d111355bdcef99bf4` |
| funcoes | 84 | `26935aeb24efee7433e06a186859d3f0` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 46 | `cd8a808a3750968e926b47dba2d1e02d` |
| politicas | 14 | `97307420e7515a917cd2a3f6b70c55b2` |
| restricoes | 83 | `6ddba5aaaead1ee02574d84b9be05511` |
| titulos | 20 | `fa6184ad7e77165ea71ec0f8891fe993` |
