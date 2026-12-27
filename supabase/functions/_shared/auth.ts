// Verifies the caller's JWT and loads their role. Used by every Edge Function.
import { createClient, SupabaseClient } from "npm:@supabase/supabase-js@2";

export type Caller = {
  userId: string;
  role: "user" | "referee" | "owner";
  client: SupabaseClient; // runs AS the caller (RLS applies)
};

export async function getCaller(req: Request): Promise<Caller | null> {
  const authHeader = req.headers.get("Authorization");
  if (!authHeader) return null;

  const client = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_ANON_KEY")!,
    { global: { headers: { Authorization: authHeader } } },
  );

  const { data: userData, error } = await client.auth.getUser();
  if (error || !userData.user) return null;

  const { data: profile } = await client
    .from("profiles")
    .select("role")
    .eq("id", userData.user.id)
    .single();

  return {
    userId: userData.user.id,
    role: (profile?.role ?? "user") as Caller["role"],
    client,
  };
}

// Service-role client: ONLY inside Edge Functions, never in the app.
export function adminClient(): SupabaseClient {
  return createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );
}
