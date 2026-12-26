-- SquidCloud next-generation metadata schema — DRAFT, NOT APPLIED.
-- Companion to docs/NEXTGEN-BACKEND-BLUEPRINT.md §4.
--
-- Invariant: no column may name a user's content. The lint in
-- scripts/check-nextgen-invariants.mjs greps this file for forbidden columns
-- (name, filename, path, mime, sha256, email, ip, user_agent) and fails the build.
--
-- Identification is always an HMAC under a scope key the server does not hold:
--   object_h  = HMAC-SHA256(scope_key, file_uuid)[0:16]
--   owner_scope / actor_h = HMAC(server_epoch_salt, user_id)[0:16]
--   member_h  = HMAC(workspace_key, user_id)[0:16]
--   chunk_tag = HMAC-SHA256(K_conv, plaintext_chunk)[0:16]

create extension if not exists pgcrypto;

-- objects ------------------------------------------------------------------
create table if not exists objects (
  object_h    bytea primary key,
  owner_scope bytea not null,
  size_class  smallint not null check (size_class between 0 and 7),
  n_chunks    smallint not null check (n_chunks between 1 and 4096),
  media_class smallint check (media_class between 0 and 15),
  state       text not null default 'pending'
              check (state in ('pending','sealed','burned','tombstoned')),
  created_at  timestamptz not null default now(),
  sealed_at   timestamptz
);
create index if not exists objects_owner_time on objects (owner_scope, created_at desc);
create index if not exists objects_pending on objects (created_at) where state = 'pending';

-- manifests ----------------------------------------------------------------
create table if not exists manifests (
  manifest_h     bytea primary key,
  object_h       bytea not null references objects(object_h) on delete cascade,
  envelope       bytea not null,
  envelope_nonce bytea not null,
  version        integer not null default 1,
  audit_seq      bigint,
  updated_at     timestamptz not null default now(),
  unique (object_h, version)
);

-- chunk references ---------------------------------------------------------
create table if not exists object_chunks (
  chunk_tag    bytea not null,
  object_h     bytea not null references objects(object_h) on delete cascade,
  idx          smallint not null,
  bytes_padded integer not null
               check (bytes_padded in (4096,16384,65536,262144,1048576,4194304,8388608)),
  primary key (chunk_tag, object_h)
);
create index if not exists object_chunks_by_object on object_chunks (object_h, idx);

create table if not exists refcounts (
  chunk_tag     bytea primary key,
  bucket        smallint not null default 1
                check (bucket in (1,2,4,8,16,32,64,128)),
  tombstoned_at timestamptz
);

create table if not exists chunk_ref_journal (
  id        bigserial primary key,
  chunk_tag bytea not null,
  delta     smallint not null check (delta in (-1,1)),
  at        timestamptz not null default now(),
  applied   boolean not null default false
);

-- tenancy ------------------------------------------------------------------
create table if not exists workspaces (
  workspace_h bytea primary key,
  owner_h     bytea not null,
  epoch       integer not null default 1,
  created_at  timestamptz not null default now()
);

create table if not exists grants (
  workspace_h bytea not null references workspaces(workspace_h) on delete cascade,
  member_h    bytea not null,
  role_code   smallint not null check (role_code between 1 and 3),
  epoch       integer not null,
  expires_at  timestamptz,
  primary key (workspace_h, member_h)
);

-- sharing: policy only, never keys ----------------------------------------
create table if not exists shares (
  share_h         bytea primary key,
  object_h        bytea not null references objects(object_h) on delete cascade,
  gate_kind       text not null default 'none' check (gate_kind in ('none','opaque')),
  gate_record     bytea,
  gate_key_age    timestamptz,
  expires_at      timestamptz,
  max_downloads   integer,
  downloads       integer not null default 0,
  attempts        integer not null default 0,
  burn_after_read boolean not null default false,
  created_at      timestamptz not null default now(),
  revoked_at      timestamptz
);

-- capability registry ------------------------------------------------------
create table if not exists cap_registry (
  function_id   text primary key,
  level         text not null check (level in ('jwt','hmac','api_key','any','none')),
  allowed_ops   text[] not null default '{}',
  max_ttl       integer not null default 300,
  justification text not null,
  owner         text not null
);

-- audit chain --------------------------------------------------------------
create table if not exists audit_log (
  seq       bigserial primary key,
  at        timestamptz not null default now(),
  actor_h   bytea,
  kind      text not null,
  payload_h bytea not null,
  payload   bytea,
  prev_hash bytea not null,
  hash      bytea not null
);

create table if not exists audit_checkpoints (
  seq          bigint primary key,
  root         bytea not null,
  signature    bytea not null,
  published_at timestamptz
);

-- identity -----------------------------------------------------------------
create table if not exists devices (
  device_h     bytea primary key,
  user_h       bytea not null,
  public_key   bytea not null,
  aaguid       uuid,
  enrolled_at  timestamptz not null default now(),
  last_seen_at timestamptz,
  revoked_at   timestamptz
);

create table if not exists webauthn_challenges (
  id         uuid primary key default gen_random_uuid(),
  binding    uuid not null,
  challenge  bytea not null,
  origin     text not null,
  rp_id      text not null,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  used_at    timestamptz
);
create index if not exists webauthn_challenges_expiry on webauthn_challenges (expires_at);

-- RLS: every table deny-all; client access only through registered
-- SECURITY DEFINER functions that derive identity from auth.uid().
alter table objects             enable row level security;
alter table manifests           enable row level security;
alter table object_chunks       enable row level security;
alter table refcounts           enable row level security;
alter table chunk_ref_journal   enable row level security;
alter table workspaces          enable row level security;
alter table grants              enable row level security;
alter table shares              enable row level security;
alter table cap_registry        enable row level security;
alter table audit_log           enable row level security;
alter table audit_checkpoints   enable row level security;
alter table devices             enable row level security;
alter table webauthn_challenges enable row level security;
