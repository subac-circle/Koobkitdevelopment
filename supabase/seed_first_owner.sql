-- Make yourself the first Owner.
-- 1) Sign up in the app and confirm your email.
-- 2) Replace the email below, then run this in the Supabase SQL Editor.
update public.profiles
set role = 'owner'
where email = 'YOUR_EMAIL@example.com';

-- Check:
select id, email, display_name, role from public.profiles where role = 'owner';
