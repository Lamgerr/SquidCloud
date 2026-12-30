-- Public upload pages use get_file_request_by_slug (definer). Direct table
-- SELECT let anyone enumerate every active request and its owner/folder.
drop policy if exists "Anyone can read active file requests by slug" on public.file_requests;
drop policy if exists "Anyone can read active file_requests by slug" on public.file_requests;
revoke select on public.file_requests from anon;
