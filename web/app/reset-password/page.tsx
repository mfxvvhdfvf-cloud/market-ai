"use client";

import { FormEvent, useEffect, useState } from "react";

const API = (process.env.NEXT_PUBLIC_API_BASE_URL || "http://localhost:8000").replace(/\/$/, "");

export default function ResetPasswordPage() {
  const [token, setToken] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);
  const [hasToken, setHasToken] = useState(false);

  useEffect(() => {
    const value = new URLSearchParams(window.location.search).get("token") || "";
    setToken(value); setHasToken(Boolean(value));
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true); setMessage("");
    try {
      const response = await fetch(`${API}/v1/auth/${hasToken ? "password-reset/confirm" : "password-reset/request"}`, {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify(hasToken ? { token, new_password: password } : { email }),
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(data.detail || `HTTP ${response.status}`);
      setMessage(data.message || "Password updated.");
    } catch (error) { setMessage(error instanceof Error ? error.message : "Request failed"); }
    finally { setBusy(false); }
  }

  return <main className="shell" dir="auto">
    <header><div className="logo">MARKET <span>AI</span></div><span className="tag">ACCOUNT RECOVERY</span></header>
    <section className="panel auth"><p className="eyebrow">SECURE ACCOUNT</p><h2>{hasToken ? "Set a new password" : "Reset your password"}</h2>
      <form onSubmit={submit}>
        {!hasToken ? <label>Email address<input type="email" required value={email} onChange={event => setEmail(event.target.value)} /></label> : <label>New password<input type="password" required minLength={10} value={password} onChange={event => setPassword(event.target.value)} /></label>}
        <button className="primary" disabled={busy}>{busy ? "Please wait…" : hasToken ? "Update password" : "Send reset instructions"}</button>
      </form>
      {message && <p className="notice">{message}</p>}
      <p className="notice"><a href="/">Return to MARKET AI</a></p>
    </section>
  </main>;
}
