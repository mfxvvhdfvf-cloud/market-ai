"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";

const API = (process.env.NEXT_PUBLIC_API_BASE_URL || "http://localhost:8000").replace(/\/$/, "");
type User = { id: string; email: string; full_name: string; is_active: boolean };
type Business = { id: string; name: string; industry: string; country: string; preferred_language: string };
type Stats = { users: number; active_users: number; businesses: number; memberships: number };
type ContentRecord = { id: string; business_id: string; platform: string; objective: string; language: string; content: string; created_at: string };

export default function Home() {
  const [language, setLanguage] = useState<"ar" | "en">("ar");
  const [token, setToken] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [fullName, setFullName] = useState("");
  const [profileName, setProfileName] = useState("");
  const [mode, setMode] = useState<"login" | "register">("login");
  const [message, setMessage] = useState("سجّل الدخول للوصول إلى مساحة عملك.");
  const [user, setUser] = useState<User | null>(null);
  const [isAdmin, setIsAdmin] = useState(false);
  const [stats, setStats] = useState<Stats | null>(null);
  const [users, setUsers] = useState<User[]>([]);
  const [businesses, setBusinesses] = useState<Business[]>([]);
  const [selectedBusiness, setSelectedBusiness] = useState("");
  const [businessName, setBusinessName] = useState("");
  const [editingBusiness, setEditingBusiness] = useState("");
  const [history, setHistory] = useState<ContentRecord[]>([]);
  const [industry, setIndustry] = useState("");
  const [country, setCountry] = useState("");
  const [objective, setObjective] = useState("");
  const [content, setContent] = useState("");
  const [busy, setBusy] = useState(false);
  const ar = language === "ar";
  const t = (arabic: string, english: string) => ar ? arabic : english;

  const request = useCallback(async (path: string, init: RequestInit = {}) => {
    const headers = new Headers(init.headers);
    headers.set("Content-Type", "application/json");
    if (token) headers.set("Authorization", `Bearer ${token}`);
    const response = await fetch(`${API}${path}`, { ...init, headers });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(data.detail || `HTTP ${response.status}`);
    return data;
  }, [token]);

  const loadBusinesses = useCallback(async () => {
    const data = await request("/v1/businesses") as Business[];
    setBusinesses(data);
    setSelectedBusiness(current => current || data[0]?.id || "");
  }, [request]);

  async function authenticate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    try {
      const endpoint = mode === "login" ? "login" : "register";
      const payload = mode === "login" ? { email, password } : { email, password, full_name: fullName };
      const data = await request(`/v1/auth/${endpoint}`, { method: "POST", body: JSON.stringify(payload) });
      setToken(data.access_token);
      setUser(data.user);
      setProfileName(data.user.full_name);
      setMessage(t("تم تسجيل الدخول بنجاح.", "Signed in successfully."));
      setPassword("");
    } catch (error) {
      setMessage(error instanceof Error ? error.message : t("تعذر الاتصال بالخادم", "Could not connect to server"));
    } finally { setBusy(false); }
  }

  useEffect(() => {
    if (!token) return;
    let cancelled = false;
    (async () => {
      try {
        const [overview, list] = await Promise.all([request("/v1/admin/overview"), request("/v1/admin/users")]);
        if (cancelled) return;
        setStats(overview); setUsers(list); setIsAdmin(true);
        setMessage(language === "ar" ? "لوحة الإدارة المركزية متصلة." : "Central administration is connected.");
      } catch {
        if (cancelled) return;
        setIsAdmin(false); setStats(null); setUsers([]);
        try {
          await loadBusinesses();
          const records = await request("/v1/ai/content/history") as ContentRecord[];
          if (!cancelled) setHistory(records);
          if (!cancelled) setMessage(language === "ar" ? "مساحة عملك جاهزة." : "Your workspace is ready.");
        } catch (error) {
          if (!cancelled) setMessage(error instanceof Error ? error.message : "API error");
        }
      }
    })();
    return () => { cancelled = true; };
  }, [token, request, loadBusinesses, language]);

  async function createBusiness(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true);
    try {
      const payload = JSON.stringify({ name: businessName, industry, country, preferred_language: language });
      if (editingBusiness) {
        const updated = await request(`/v1/businesses/${editingBusiness}`, { method: "PATCH", body: payload });
        setBusinesses(current => current.map(item => item.id === updated.id ? updated : item));
        setMessage(t("تم تحديث النشاط التجاري.", "Business updated."));
      } else {
        const created = await request("/v1/businesses", { method: "POST", body: payload });
        setBusinesses(current => [created, ...current]); setSelectedBusiness(created.id);
        setMessage(t("تم إنشاء النشاط التجاري.", "Business created."));
      }
      setEditingBusiness(""); setBusinessName(""); setIndustry(""); setCountry("");
    } catch (error) { setMessage(error instanceof Error ? error.message : "Request failed"); }
    finally { setBusy(false); }
  }

  async function updateProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true);
    try {
      const updated = await request("/v1/auth/me", { method: "PATCH", body: JSON.stringify({ full_name: profileName }) });
      setUser(updated);
      setMessage(t("تم تحديث الملف الشخصي.", "Profile updated."));
    } catch (error) { setMessage(error instanceof Error ? error.message : "Profile update failed"); }
    finally { setBusy(false); }
  }

  async function loadHistory() {
    try { setHistory(await request("/v1/ai/content/history") as ContentRecord[]); }
    catch (error) { setMessage(error instanceof Error ? error.message : "History unavailable"); }
  }

  async function generateContent(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true); setContent("");
    try {
      const result = await request("/v1/ai/content/generate", { method: "POST", body: JSON.stringify({ business_id: selectedBusiness, platform: "instagram", objective, tone: "professional", language }) });
      setContent(result.content); await loadHistory(); setMessage(t("تم إنشاء المحتوى.", "Content generated."));
    } catch (error) { setMessage(error instanceof Error ? error.message : "AI request failed"); }
    finally { setBusy(false); }
  }

  async function toggle(target: User) {
    try {
      await request(`/v1/admin/users/${target.id}/status?is_active=${!target.is_active}`, { method: "PATCH" });
      setUsers(old => old.map(item => item.id === target.id ? { ...item, is_active: !item.is_active } : item));
    } catch (error) { setMessage(error instanceof Error ? error.message : "Could not update user"); }
  }

  function logout() {
    setToken(""); setUser(null); setStats(null); setUsers([]); setBusinesses([]); setContent(""); setHistory([]); setEditingBusiness(""); setIsAdmin(false);
  }

  return <main className="shell" dir={ar ? "rtl" : "ltr"}>
    <header><div className="logo">MARKET <span>AI</span></div><div className="header-actions"><span className="tag">{t("منصة التسويق الذكي", "AI Marketing OS")}</span><button className="ghost" onClick={() => setLanguage(ar ? "en" : "ar")}>{ar ? "English" : "العربية"}</button></div></header>
    <section className="hero"><p className="eyebrow">MARKET AI / COMMAND CENTER</p><h1>{t("التسويق الذكي،", "Intelligent marketing,")}<br/><span>{t("تحت السيطرة.", "under control.")}</span></h1><p className="lead">{t("منصة موحدة لإدارة نشاطك التجاري، إنشاء المحتوى بالذكاء الاصطناعي، ومتابعة عمليات المنصة.", "A unified workspace to manage your business, generate AI content and oversee platform operations.")}</p></section>
    {!token ? <section className="panel auth"><div className="panel-head"><div><p className="eyebrow">SECURE ACCESS</p><h2>{mode === "login" ? t("تسجيل الدخول", "Sign in") : t("إنشاء حساب", "Create account")}</h2></div><button className="ghost" onClick={() => setMode(mode === "login" ? "register" : "login")}>{mode === "login" ? t("حساب جديد", "Create account") : t("لدي حساب", "I have an account")}</button></div><form onSubmit={authenticate}>
      {mode === "register" && <label>{t("الاسم الكامل", "Full name")}<input required minLength={2} value={fullName} onChange={event => setFullName(event.target.value)} /></label>}
      <label>{t("البريد الإلكتروني", "Email address")}<input type="email" required value={email} onChange={event => setEmail(event.target.value)} placeholder="name@company.com" /></label>
      <label>{t("كلمة المرور", "Password")}<input type="password" required minLength={mode === "register" ? 10 : 1} value={password} onChange={event => setPassword(event.target.value)} placeholder="••••••••••" /></label>
      <button className="primary" disabled={busy}>{busy ? t("جارٍ الاتصال...", "Connecting...") : mode === "login" ? t("دخول آمن", "Sign in") : t("إنشاء الحساب", "Create account")}</button>
    </form>{mode === "login" && <p className="notice"><a href="/reset-password">{t("نسيت كلمة المرور؟", "Forgot password?")}</a></p>}<p className="notice">{message}</p></section> : <>
      <section className="panel"><div className="panel-head"><div><p className="eyebrow">{isAdmin ? "CENTRAL ADMINISTRATION" : "YOUR WORKSPACE"}</p><h2>{t("مرحباً،", "Welcome,")} {user?.full_name}</h2></div><button className="ghost" onClick={logout}>{t("تسجيل الخروج", "Sign out")}</button></div><p className="notice">{message}</p>
        {isAdmin && stats && <div className="grid metrics">{[[t("المستخدمون", "Users"), stats.users], [t("النشطون", "Active"), stats.active_users], [t("الشركات", "Businesses"), stats.businesses], [t("العضويات", "Memberships"), stats.memberships]].map(([label, value]) => <article key={String(label)}><b>● LIVE</b><h2>{value}</h2><p>{label}</p></article>)}</div>}
      </section>
      {!isAdmin && <section className="panel"><p className="eyebrow">PROFILE</p><h2>{t("الملف الشخصي", "Profile")}</h2><form onSubmit={updateProfile} className="business-form"><label>{t("الاسم الكامل", "Full name")}<input required minLength={2} value={profileName} onChange={event => setProfileName(event.target.value)} /></label><button className="primary" disabled={busy}>{t("حفظ الملف الشخصي", "Save profile")}</button></form></section>}
      {isAdmin ? <section className="panel"><div className="panel-head"><div><p className="eyebrow">ACCESS CONTROL</p><h2>{t("إدارة المستخدمين", "User management")}</h2></div><span className="tag">{t("آخر 200 حساب", "Latest 200 accounts")}</span></div><div className="table-wrap"><table><thead><tr><th>{t("المستخدم", "User")}</th><th>{t("البريد", "Email")}</th><th>{t("الحالة", "Status")}</th><th>{t("إجراء", "Action")}</th></tr></thead><tbody>{users.map(item => <tr key={item.id}><td>{item.full_name}</td><td>{item.email}</td><td><span className={item.is_active ? "state on" : "state off"}>{item.is_active ? t("نشط", "Active") : t("موقوف", "Disabled")}</span></td><td><button className="ghost" onClick={() => toggle(item)}>{item.is_active ? t("إيقاف", "Disable") : t("تفعيل", "Enable")}</button></td></tr>)}</tbody></table></div></section> : <>
        <section className="panel"><div className="panel-head"><div><p className="eyebrow">BUSINESS PORTFOLIO</p><h2>{t("أنشطتك التجارية", "Your businesses")}</h2></div><span className="tag">{businesses.length} {t("نشاط", "businesses")}</span></div>
          {businesses.length > 0 && <div className="business-list">{businesses.map(item => <div key={item.id} className="business-row"><button className={selectedBusiness === item.id ? "business selected" : "business"} onClick={() => setSelectedBusiness(item.id)}><b>{item.name}</b><span>{item.industry} · {item.country}</span></button><button className="ghost" onClick={() => { setSelectedBusiness(item.id); setEditingBusiness(item.id); setBusinessName(item.name); setIndustry(item.industry); setCountry(item.country); }}>{t("تعديل", "Edit")}</button></div>)}</div>}
          <form onSubmit={createBusiness} className="business-form"><label>{t("اسم النشاط", "Business name")}<input required minLength={2} value={businessName} onChange={event => setBusinessName(event.target.value)} /></label><label>{t("المجال", "Industry")}<input required minLength={2} value={industry} onChange={event => setIndustry(event.target.value)} /></label><label>{t("الدولة", "Country")}<input required minLength={2} value={country} onChange={event => setCountry(event.target.value)} /></label><button className="primary" disabled={busy}>{editingBusiness ? t("حفظ التعديلات", "Save changes") : t("إضافة النشاط", "Add business")}</button>{editingBusiness && <button type="button" className="ghost" onClick={() => { setEditingBusiness(""); setBusinessName(""); setIndustry(""); setCountry(""); }}>{t("إلغاء", "Cancel")}</button>}</form>
        </section>
        <section className="panel"><p className="eyebrow">AI STUDIO</p><h2>{t("مصنع المحتوى", "AI Content Studio")}</h2><form onSubmit={generateContent}><label>{t("هدف المحتوى", "Content objective")}<input required minLength={3} value={objective} onChange={event => setObjective(event.target.value)} placeholder={t("مثال: إطلاق منتج جديد", "e.g. Launch a new product")} /></label><button className="primary" disabled={busy || !selectedBusiness}>{busy ? t("جارٍ الإنشاء...", "Generating...") : t("إنشاء منشور Instagram", "Generate Instagram post")}</button></form>{content && <article className="generated"><p className="eyebrow">GENERATED CONTENT</p><p>{content}</p></article>}<div className="panel-head"><h3>{t("سجل المحتوى", "Content history")}</h3><button className="ghost" onClick={loadHistory}>{t("تحديث السجل", "Refresh history")}</button></div>{history.map(record => <article className="generated" key={record.id}><small>{record.platform} · {record.objective} · {new Date(record.created_at).toLocaleString(ar ? "ar" : "en")}</small><p>{record.content}</p></article>)}</section>
      </>}
    </>}
    <section id="features" className="grid"><article><b>01 / AI STUDIO</b><h2>{t("مصنع المحتوى", "AI Studio")}</h2><p>{t("إنشاء المحتوى يتطلب إعداد مزود AI في الخادم.", "Content generation requires an AI provider configured on the backend.")}</p></article><article><b>02 / BILLING</b><h2>{t("الاشتراكات", "Subscriptions")}</h2><p>{t("كتالوج الخطط تجريبي؛ الدفع والتحصيل غير مفعلين.", "Plan catalog is a draft; payments are not enabled.")}</p></article><article><b>03 / CONNECTORS</b><h2>{t("قنوات التواصل", "Social channels")}</h2><p>{t("تكاملات OAuth تحتاج إعداد تطبيقات المزودين وإكمال تدفق التفويض.", "OAuth integrations still need provider apps and complete authorization flows.")}</p></article></section>
    <footer>MARKET AI · {t("لوحة الإدارة المركزية", "Central Administration")} · API: {API}</footer>
  </main>;
}
