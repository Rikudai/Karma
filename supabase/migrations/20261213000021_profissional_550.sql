-- Profissional com histerese: entra com saldo de 550 ou mais e, depois de entrar, só cai abaixo de 500. Entre 500 e
-- 549,99 vale o nível que a pessoa já tinha. A memória é a própria karma_balances.category, que private.apply_karma
-- (o único lugar que muda saldos) já grava a cada mudança. Os outros limites não mudam.

-- Nível sem memória: quem nunca foi Profissional. Usado pelos testes e como base do nível com memória.
create or replace function private.category(net numeric) returns text
language sql immutable set search_path = '' as $$
  select case
    when net >= 550 then 'profissional'
    when net > 300 then 'gente_boa'
    when net >= -100 then 'indiferente'
    when net >= -300 then 'amador'
    when net >= -600 then 'preguicoso'
    else 'desleixado'
  end
$$;

-- Nível com memória: prev é o nível gravado antes da mudança de saldo.
create function private.category(net numeric, prev text) returns text
language sql immutable set search_path = '' as $$
  select case
    when prev = 'profissional' and net >= 500 then 'profissional'
    else private.category(net)
  end
$$;

-- Igual à migração 5, só que o nível novo leva em conta o anterior.
create or replace function private.apply_karma(p_user uuid, p_kind text, p_pos numeric, p_neg numeric, p_task uuid,
  p_key text, p_now timestamptz) returns boolean
language plpgsql security definer set search_path = '' as $$
declare
  b public.karma_balances;
  v_pos numeric;
  v_neg numeric;
  v_cat text;
begin
  select * into b from public.karma_balances where user_id = p_user for update;
  if not found or exists (select 1 from public.karma_events where event_key = p_key) then return false; end if;
  v_pos := least(1500, greatest(0, b.positive + p_pos));
  v_neg := least(1500, greatest(0, b.negative + p_neg));
  v_cat := private.category(v_pos - v_neg, b.category);
  insert into public.karma_events (user_id, kind, delta_positive, delta_negative, task_id, event_key, at)
    values (p_user, p_kind, v_pos - b.positive, v_neg - b.negative, p_task, p_key, p_now);
  update public.karma_balances set positive = v_pos, negative = v_neg, category = v_cat,
    hit_bottom = hit_bottom or v_cat = 'desleixado' where user_id = p_user;
  if v_cat <> b.category then
    perform private.enqueue(p_user, 'categoria', null, jsonb_build_object('from', b.category, 'to', v_cat),
      false, 'categoria:' || p_key, p_now);
  end if;
  return true;
end $$;

-- Quem já tem 550 ou mais vira Profissional agora, sem aviso. Antes da 21 ninguém era Profissional com menos de 1000,
-- então quem está entre 500 e 549,99 nunca entrou pela regra nova e continua Gente Boa. Os demais não mudam.
update public.karma_balances set category = private.category(positive - negative, category)
  where category is distinct from private.category(positive - negative, category);

select private.apply_grants();
