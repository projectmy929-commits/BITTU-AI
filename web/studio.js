import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL = "https://pwxnrkaqgqpktyflmvxq.supabase.co";
const SUPABASE_PUBLISHABLE_KEY = "sb_publishable_s0cWWKgXsXUBzcNKjLnxoA_9Z__-qlN";
const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, {
  auth: { persistSession: true, autoRefreshToken: true, detectSessionInUrl: true }
});

const identity = document.getElementById("studioIdentity");

async function verifySession() {
  const { data, error } = await supabase.auth.getSession();
  if (error || !data.session) {
    window.location.replace("./");
    return;
  }
  identity.textContent = data.session.user?.email || "Signed in";
  identity.classList.add("online");
}

await verifySession();

supabase.auth.onAuthStateChange((_event, session) => {
  if (!session) {
    window.location.replace("./");
    return;
  }
  identity.textContent = session.user?.email || "Signed in";
  identity.classList.add("online");
});
