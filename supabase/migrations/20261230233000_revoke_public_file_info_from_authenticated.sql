-- No client caller; share pages use get_shared_file_info through the service
-- role. Keep the public-file metadata RPC out of the JWT surface.
revoke execute on function public.get_public_file_info(uuid) from authenticated, anon;
