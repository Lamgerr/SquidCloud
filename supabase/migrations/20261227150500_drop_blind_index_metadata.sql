-- Removes the blind-index metadata experiment (20261227120500). It stored
-- HMAC'd search tokens per filename, which narrows guesses for filenames with
-- low entropy and still let the server enumerate which entries share a term.
-- Nothing read these tables; the sealed index supersedes them wholesale.
drop table if exists public.file_metadata_v2;
drop table if exists public.metadata_chain_heads;
