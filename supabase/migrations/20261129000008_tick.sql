-- Um passo do relógio. Cada etapa tem o próprio bloco: erro em uma não desfaz as outras.
create function private.tick(p_now timestamptz) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare r jsonb := '{}';
begin
  begin r := r || jsonb_build_object('vencidas', private.process_expirations(p_now));
  exception when others then r := r || jsonb_build_object('erro_vencidas', sqlerrm); end;
  begin r := r || jsonb_build_object('agenda', private.process_schedules(p_now));
  exception when others then r := r || jsonb_build_object('erro_agenda', sqlerrm); end;
  -- Um minuto de folga: conclusão das 23:59:59 ainda sendo gravada conta para o dia dela.
  begin r := r || jsonb_build_object('dias', private.process_days(p_now - interval '1 minute'));
  exception when others then r := r || jsonb_build_object('erro_dias', sqlerrm); end;
  begin r := r || jsonb_build_object('avisos', private.process_reminders(p_now));
  exception when others then r := r || jsonb_build_object('erro_avisos', sqlerrm); end;
  if r ?| array['erro_vencidas','erro_agenda','erro_dias','erro_avisos'] then raise warning 'karma tick: %', r; end if;
  return r;
end $$;

select private.apply_grants();
