-- Só no Supabase: pg_cron e Realtime não existem no banco de teste local.
create extension if not exists pg_cron;

select cron.schedule('karma_tick', '* * * * *', 'select private.tick(now())');
select cron.schedule('karma_limpeza', '17 6 * * *', $$
  delete from cron.job_run_details where end_time < now() - interval '3 days';
  delete from public.notification_outbox where created_at < now() - interval '30 days';
  delete from private.invite_quota where created_at < now() - interval '2 days';
  delete from public.schedule_runs where occurrence_date < current_date - 60;
$$);

alter publication supabase_realtime add table
  public.notification_outbox, public.tasks, public.karma_balances, public.group_members, public.task_lists;
