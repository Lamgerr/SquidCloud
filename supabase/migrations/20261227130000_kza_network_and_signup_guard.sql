-- Network reputation, disposable-email blocking, duplicate-identity tracking,
-- and geo policy that actually follows its own rules.
-- All tables here are service_role only: they contain abuse intelligence, not
-- user-facing data, and must never be readable by a signed-in user.

create table if not exists public.kza_ip_intel (
  ip text primary key,
  is_hosting boolean not null default false,
  is_proxy boolean not null default false,
  asn text,
  org text,
  country text,
  source text not null default 'none',
  checked_at timestamptz not null default now(),
  expires_at timestamptz not null default now() + interval '24 hours'
);
alter table public.kza_ip_intel enable row level security;
alter table public.kza_ip_intel force row level security;
revoke all on public.kza_ip_intel from anon, authenticated;
grant all on public.kza_ip_intel to service_role;

create table if not exists public.kza_blocked_email_domains (
  domain text primary key,
  reason text not null default 'disposable',
  source text not null default 'seed',
  added_at timestamptz not null default now()
);
alter table public.kza_blocked_email_domains enable row level security;
alter table public.kza_blocked_email_domains force row level security;
revoke all on public.kza_blocked_email_domains from anon, authenticated;
grant all on public.kza_blocked_email_domains to service_role;

insert into public.kza_blocked_email_domains (domain) values
  ('mailinator.com'),('guerrillamail.com'),('guerrillamail.net'),('sharklasers.com'),
  ('10minutemail.com'),('10minutemail.net'),('tempmail.com'),('temp-mail.org'),
  ('throwawaymail.com'),('yopmail.com'),('yopmail.net'),('getnada.com'),('nada.email'),
  ('dispostable.com'),('maildrop.cc'),('trashmail.com'),('trashmail.net'),
  ('fakeinbox.com'),('mintemail.com'),('mohmal.com'),('emailondeck.com'),
  ('mailnesia.com'),('spamgourmet.com'),('mytemp.email'),('tempr.email'),
  ('discard.email'),('mailcatch.com'),('inboxkitten.com'),('moakt.com'),
  ('burnermail.io'),('tempinbox.com'),('throwaway.email'),('emailfake.com'),
  ('generator.email'),('tempmailo.com'),('1secmail.com'),('1secmail.net'),
  ('1secmail.org'),('guerrillamailblock.com'),('grr.la'),('pokemail.net'),
  ('spam4.me'),('bccto.me'),('chacuo.net'),('mailto.plus'),('fexpost.com'),
  ('mailpoof.com'),('tempail.com'),('tempmailaddress.com'),('smailpro.com'),
  ('luxusmail.org'),('vomoto.com'),('eyepaste.com'),('mail-temp.com')
on conflict (domain) do nothing;

create table if not exists public.kza_identity_links (
  id bigserial primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  kind text not null check (kind in ('email_norm','email_domain','phone','device','ip','asn')),
  value_hash text not null,
  first_seen timestamptz not null default now(),
  unique (kind, value_hash, user_id)
);
create index if not exists kza_identity_links_lookup on public.kza_identity_links (kind, value_hash);
alter table public.kza_identity_links enable row level security;
alter table public.kza_identity_links force row level security;
revoke all on public.kza_identity_links from anon, authenticated;
grant all on public.kza_identity_links to service_role;

create table if not exists public.kza_signup_decisions (
  id bigserial primary key,
  email_hash text,
  email_domain text,
  ip text,
  country text,
  allow boolean not null,
  score int not null default 0,
  reasons text[] not null default '{}',
  created_at timestamptz not null default now()
);
alter table public.kza_signup_decisions enable row level security;
alter table public.kza_signup_decisions force row level security;
revoke all on public.kza_signup_decisions from anon, authenticated;
grant all on public.kza_signup_decisions to service_role;

create table if not exists public.kza_settings (
  key text primary key,
  value jsonb not null,
  updated_at timestamptz not null default now()
);
alter table public.kza_settings enable row level security;
alter table public.kza_settings force row level security;
revoke all on public.kza_settings from anon, authenticated;
grant all on public.kza_settings to service_role;

-- blocklist keeps today's behaviour; allowlist enforces the 8 allow rows, which
-- is what those rows imply. Flip deliberately, never by default.
insert into public.kza_settings (key, value) values
  ('geo_mode', '"blocklist"'::jsonb),
  ('geo_fail_closed', 'false'::jsonb),
  ('vpn_block', 'true'::jsonb),
  ('datacenter_block', 'true'::jsonb)
on conflict (key) do nothing;

create or replace function public.kza_geo_evaluate(p_country text)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_country text := upper(nullif(btrim(coalesce(p_country, '')), ''));
  v_mode text := 'blocklist';
  v_fail_closed boolean := false;
  v_rule record;
  v_allow_count int;
begin
  select coalesce(value #>> '{}', 'blocklist') into v_mode from kza_settings where key = 'geo_mode';
  select coalesce((value)::text::boolean, false) into v_fail_closed from kza_settings where key = 'geo_fail_closed';

  if v_country is null or v_country = 'UNKNOWN' or length(v_country) <> 2 then
    return jsonb_build_object('blocked', v_fail_closed, 'reason', 'Unknown region', 'country', null);
  end if;

  select action, reason into v_rule from kza_geo_fence where country_code = v_country limit 1;
  if v_rule.action = 'block' then
    return jsonb_build_object('blocked', true, 'reason', coalesce(v_rule.reason, 'Region not supported'), 'country', v_country);
  end if;

  if v_mode = 'allowlist' then
    select count(*) into v_allow_count from kza_geo_fence where action = 'allow';
    if v_allow_count > 0 and v_rule.action is distinct from 'allow' then
      return jsonb_build_object('blocked', true, 'reason', 'Region not supported', 'country', v_country);
    end if;
  end if;

  return jsonb_build_object('blocked', false, 'reason', v_rule.reason, 'country', v_country);
end $$;
revoke all on function public.kza_geo_evaluate(text) from public, anon, authenticated;
grant execute on function public.kza_geo_evaluate(text) to service_role;

-- Legacy entry point keeps working for existing clients but now shares the
-- corrected rules and a pinned search_path.
create or replace function public.kza_check_country_block(p_country text)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
  return kza_geo_evaluate(p_country);
end $$;
revoke all on function public.kza_check_country_block(text) from public, anon;
grant execute on function public.kza_check_country_block(text) to authenticated, service_role;

-- Duplicate-identity lookup. Normalises Gmail dots and +tags so
-- john.doe+1@gmail.com and johndoe@gmail.com collide.
create or replace function public.kza_email_norm_hash(p_email text)
returns text
language sql
immutable
as $$
  select encode(digest(
    case
      when lower(split_part(p_email, '@', 2)) in ('gmail.com','googlemail.com')
        then replace(split_part(split_part(lower(p_email), '@', 1), '+', 1), '.', '') || '@gmail.com'
      else lower(split_part(p_email, '@', 1)) || '@' || lower(split_part(p_email, '@', 2))
    end, 'sha256'), 'hex')
$$;

create or replace function public.kza_email_taken(p_email text)
returns boolean
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare v_hash text := kza_email_norm_hash(p_email);
begin
  return exists (
    select 1 from auth.users u
     where kza_email_norm_hash(coalesce(u.email, '')) = v_hash
  ) or exists (
    select 1 from kza_identity_links l
     where l.kind = 'email_norm' and l.value_hash = v_hash
  );
end $$;
revoke all on function public.kza_email_taken(text) from public, anon, authenticated;
grant execute on function public.kza_email_taken(text) to service_role;

-- Close the PUBLIC executable grant left on the earlier helper functions: the
-- default grant to PUBLIC is not removed by revoking from anon/authenticated.
revoke all on function public.doc_fetch_allowed(text, int, interval) from public;
revoke all on function public.share_attempt_allowed(text, text, int, interval) from public;
revoke all on function public.share_attempt_allowed_share(text, int, interval) from public;
revoke all on function public.kza_email_norm_hash(text) from public, anon, authenticated;
