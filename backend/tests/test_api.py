def test_health(client):
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "healthy"

def test_register_login_and_business_tenant_scope(client):
    r = client.post("/v1/auth/register", json={"email":"owner@example.com","full_name":"Store Owner","password":"StrongPass123!"})
    assert r.status_code == 201, r.text
    token = r.json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}
    me = client.get("/v1/auth/me", headers=headers)
    assert me.status_code == 200
    b = client.post("/v1/businesses", headers=headers, json={"name":"Demo Store","industry":"Retail","country":"Saudi Arabia","preferred_language":"ar"})
    assert b.status_code == 201, b.text
    assert len(client.get("/v1/businesses", headers=headers).json()) == 1
    outsider = client.post("/v1/auth/register", json={"email":"other@example.com","full_name":"Other User","password":"StrongPass123!"})
    other_token = outsider.json()["access_token"]
    denied = client.get(f"/v1/businesses/{b.json()['id']}", headers={"Authorization":f"Bearer {other_token}"})
    assert denied.status_code == 404

def test_duplicate_email_rejected(client):
    payload = {"email":"same@example.com","full_name":"Test User","password":"StrongPass123!"}
    assert client.post("/v1/auth/register", json=payload).status_code == 201
    assert client.post("/v1/auth/register", json=payload).status_code == 409

def test_admin_requires_allowlisted_email(client, monkeypatch):
    from app.config import settings
    monkeypatch.setattr(settings, "admin_emails", "admin@example.com")
    r = client.post("/v1/auth/register", json={"email":"admin@example.com","full_name":"Platform Admin","password":"StrongPass123!"})
    headers = {"Authorization": f"Bearer {r.json()['access_token']}"}
    overview = client.get("/v1/admin/overview", headers=headers)
    assert overview.status_code == 200
    assert overview.json()["users"] == 1
    assert client.get("/v1/admin/users", headers=headers).status_code == 200

def test_non_admin_cannot_access_admin_routes(client, monkeypatch):
    from app.config import settings
    monkeypatch.setattr(settings, "admin_emails", "admin@example.com")
    r = client.post("/v1/auth/register", json={"email":"member@example.com","full_name":"Normal Member","password":"StrongPass123!"})
    headers = {"Authorization": f"Bearer {r.json()['access_token']}"}
    assert client.get("/v1/admin/overview", headers=headers).status_code == 403

def test_billing_and_integrations_report_unconfigured_truthfully(client):
    r = client.post("/v1/auth/register", json={"email":"connect@example.com","full_name":"Connect User","password":"StrongPass123!"})
    headers = {"Authorization": f"Bearer {r.json()['access_token']}"}
    billing = client.get("/v1/billing/status", headers=headers)
    assert billing.status_code == 200
    assert billing.json()["live"] is False
    integrations = client.get("/v1/integrations", headers=headers)
    assert integrations.status_code == 200
    assert all(item["live"] is False for item in integrations.json())
    assert client.post("/v1/integrations/meta/authorize", headers=headers).status_code == 503

def test_password_reset_flow_and_reset_tokens_are_not_access_tokens(client, monkeypatch):
    from app.config import settings
    import app.routers.auth as auth_router
    monkeypatch.setattr(settings, "smtp_host", "smtp.example.test")
    monkeypatch.setattr(settings, "smtp_from_email", "noreply@example.test")
    sent = {}
    monkeypatch.setattr(auth_router, "send_password_reset_email", lambda recipient, token: sent.update(recipient=recipient, token=token))
    created = client.post("/v1/auth/register", json={"email":"reset@example.com","full_name":"Reset User","password":"OldPassword123!"})
    assert created.status_code == 201
    request = client.post("/v1/auth/password-reset/request", json={"email":"reset@example.com"})
    assert request.status_code == 200
    assert sent["recipient"] == "reset@example.com"
    reset_as_auth = client.get("/v1/auth/me", headers={"Authorization": f"Bearer {sent['token']}"})
    assert reset_as_auth.status_code == 401
    confirmed = client.post("/v1/auth/password-reset/confirm", json={"token":sent["token"],"new_password":"NewPassword456!"})
    assert confirmed.status_code == 200
    old_access = client.get("/v1/auth/me", headers={"Authorization": f"Bearer {created.json()['access_token']}"})
    assert old_access.status_code == 401
    reused_reset = client.post("/v1/auth/password-reset/confirm", json={"token":sent["token"],"new_password":"AnotherPassword789!"})
    assert reused_reset.status_code == 400
    login = client.post("/v1/auth/login", json={"email":"reset@example.com","password":"NewPassword456!"})
    assert login.status_code == 200

def test_password_reset_reports_missing_mail_configuration(client, monkeypatch):
    from app.config import settings
    monkeypatch.setattr(settings, "smtp_host", "")
    monkeypatch.setattr(settings, "smtp_from_email", "")
    response = client.post("/v1/auth/password-reset/request", json={"email":"nobody@example.com"})
    assert response.status_code == 503
    assert "not configured" in response.json()["detail"]

def test_cors_preflight_allows_configured_web_origin(client):
    response = client.options("/v1/auth/login", headers={
        "Origin": "http://localhost:3000",
        "Access-Control-Request-Method": "POST",
        "Access-Control-Request-Headers": "authorization,content-type",
    })
    assert response.status_code == 200
    assert response.headers.get("access-control-allow-origin") == "http://localhost:3000"

def test_profile_update_business_update_and_ai_history(client, monkeypatch):
    import app.routers.ai as ai_router
    monkeypatch.setattr(ai_router, "generate_marketing_content", lambda **kwargs: "A real generated test post")
    registered = client.post("/v1/auth/register", json={"email":"workspace@example.com","full_name":"Workspace Owner","password":"StrongPass123!"})
    headers = {"Authorization": f"Bearer {registered.json()['access_token']}"}

    profile = client.patch("/v1/auth/me", headers=headers, json={"full_name":"Updated Owner"})
    assert profile.status_code == 200
    assert profile.json()["full_name"] == "Updated Owner"

    created = client.post("/v1/businesses", headers=headers, json={"name":"Old Shop","industry":"Retail","country":"Türkiye","preferred_language":"ar"})
    assert created.status_code == 201
    business_id = created.json()["id"]
    updated = client.patch(f"/v1/businesses/{business_id}", headers=headers, json={"name":"New Shop","industry":"Fashion","country":"Türkiye","preferred_language":"en"})
    assert updated.status_code == 200
    assert updated.json()["name"] == "New Shop"
    assert updated.json()["preferred_language"] == "en"

    generated = client.post("/v1/ai/content/generate", headers=headers, json={"business_id":business_id,"platform":"instagram","objective":"Launch a new collection","tone":"professional","language":"en"})
    assert generated.status_code == 200, generated.text
    assert generated.json()["content"] == "A real generated test post"
    history = client.get("/v1/ai/content/history", headers=headers)
    assert history.status_code == 200
    assert len(history.json()) == 1
    assert history.json()[0]["id"] == generated.json()["id"]


def test_business_update_is_tenant_scoped(client):
    owner = client.post("/v1/auth/register", json={"email":"owner2@example.com","full_name":"Owner Two","password":"StrongPass123!"})
    other = client.post("/v1/auth/register", json={"email":"other2@example.com","full_name":"Other Two","password":"StrongPass123!"})
    owner_headers = {"Authorization": f"Bearer {owner.json()['access_token']}"}
    other_headers = {"Authorization": f"Bearer {other.json()['access_token']}"}
    business = client.post("/v1/businesses", headers=owner_headers, json={"name":"Private Shop","industry":"Retail","country":"Türkiye"})
    denied = client.patch(f"/v1/businesses/{business.json()['id']}", headers=other_headers, json={"name":"Hijack","industry":"Retail","country":"Türkiye","preferred_language":"ar"})
    assert denied.status_code == 404
