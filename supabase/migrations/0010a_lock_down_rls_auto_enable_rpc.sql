-- Already applied in production as "lock_down_rls_auto_enable_rpc" (2026-10-13); source was missing from repo.
-- Reconstructed from the live ACL (only postgres + service_role may execute). Idempotent.
revoke execute on function public.rls_auto_enable() from public, anon, authenticated;
