-- Registry truth pass against the deployed estate.
-- kza-sentinel: anonymous callers could forge verdicts through forced_* fields.
-- url-resolve: code already requires a bearer; the row lied.
update public.kza_prel_registry set required_auth_level = 'jwt'
 where function_id in ('kza-sentinel', 'url-resolve');

-- Registered but never deployed; dead rows invite false confidence.
delete from public.kza_prel_registry
 where function_id in ('cli-guard', 'maxelpay-proxy');
