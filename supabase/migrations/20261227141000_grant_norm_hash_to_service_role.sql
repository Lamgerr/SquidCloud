-- kza_email_norm_hash was revoked from PUBLIC (which is what removed the default
-- grant); the signup guard calls it with the service role, so grant it back to
-- that role only.
grant execute on function public.kza_email_norm_hash(text) to service_role;
