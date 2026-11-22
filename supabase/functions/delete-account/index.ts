// Sunup: "Delete my account".
//
// Called by the app (supabase-kt's functions.invoke) with the signed-in person's access token in
// the Authorization header. It deletes exactly that person: the Auth user, and with it every row
// that points at it with "on delete cascade" (profiles now, the backup tables later).
//
// It needs the project's secret key, which only exists here on Supabase's servers. Supabase
// fills in SUPABASE_URL and the key by itself: SUPABASE_SECRET_KEYS on projects with the newer
// keys (a JSON object, {"default": "sb_secret_..."}), SUPABASE_SERVICE_ROLE_KEY on older ones.
// Deploying: docs/SUPABASE.md.

import { createClient } from "npm:@supabase/supabase-js@2";

const json = (body: unknown, status: number) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });

/** The newer secret key if this project has one, else the legacy service role key. */
function secretKeyFromEnvironment(): string | undefined {
  const newer = Deno.env.get("SUPABASE_SECRET_KEYS");
  if (newer) {
    try {
      const keys = JSON.parse(newer) as Record<string, string>;
      const key = keys["default"] ?? Object.values(keys)[0];
      if (key) return key;
    } catch (_) {
      // Not JSON: fall through to the legacy key.
    }
  }
  return Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? undefined;
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") return json({ error: "method_not_allowed" }, 405);

  const token = (request.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "").trim();
  if (!token) return json({ error: "not_signed_in" }, 401);

  const url = Deno.env.get("SUPABASE_URL");
  const secretKey = secretKeyFromEnvironment();
  if (!url || !secretKey) return json({ error: "not_configured" }, 500);

  const admin = createClient(url, secretKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  // Who is asking? The token is checked by Supabase Auth itself; the id is never taken from the request body.
  const { data, error } = await admin.auth.getUser(token);
  if (error) {
    const problem = error as { status?: number; code?: string };
    // The account is already gone (deleted a moment ago, or from another phone): nothing left to delete.
    if (problem.code === "user_not_found") return json({ deleted: true }, 200);
    if (problem.status === 401 || problem.status === 403) return json({ error: "not_signed_in" }, 401);
    // Supabase Auth could not be asked. Never answer "not signed in" for that: the app must
    // not conclude the account is gone.
    console.error("delete-account: could not check the caller", error.message);
    return json({ error: "auth_unavailable" }, 503);
  }
  if (!data?.user) return json({ error: "not_signed_in" }, 401);

  const { error: deleteError } = await admin.auth.admin.deleteUser(data.user.id);
  if (deleteError) {
    console.error("delete-account failed", deleteError.message);
    return json({ error: "delete_failed" }, 500);
  }

  return json({ deleted: true }, 200);
});
