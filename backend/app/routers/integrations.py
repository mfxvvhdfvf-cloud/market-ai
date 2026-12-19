import secrets
from urllib.parse import urlencode
from fastapi import APIRouter, Depends, HTTPException
from app.config import settings
from app.dependencies import get_current_user
from app.models import User

router = APIRouter(prefix="/integrations", tags=["Integrations"])
PROVIDERS = {
    "meta": (settings.meta_client_id, settings.meta_redirect_uri, "https://www.facebook.com/v21.0/dialog/oauth", "public_profile,pages_show_list,pages_read_engagement"),
    "google": (settings.google_client_id, settings.google_redirect_uri, "https://accounts.google.com/o/oauth2/v2/auth", "openid email profile"),
    "tiktok": (settings.tiktok_client_key, settings.tiktok_redirect_uri, "https://www.tiktok.com/v2/auth/authorize/", "user.info.basic,video.list"),
    "linkedin": (settings.linkedin_client_id, settings.linkedin_redirect_uri, "https://www.linkedin.com/oauth/v2/authorization", "openid profile email"),
}

@router.get("")
def integration_status(_: User = Depends(get_current_user)):
    return [{"provider": name, "configured": bool(client_id and redirect_uri), "status": "credentials_configured_oauth_pending" if client_id and redirect_uri else "needs_credentials", "live": False, "token_exchange": "not_implemented"} for name, (client_id, redirect_uri, _, _) in PROVIDERS.items()]

@router.post("/{provider}/authorize")
def authorize(provider: str, user: User = Depends(get_current_user)):
    if provider not in PROVIDERS:
        raise HTTPException(status_code=404, detail="Unsupported provider")
    client_id, redirect_uri, endpoint, scopes = PROVIDERS[provider]
    if not client_id or not redirect_uri:
        raise HTTPException(status_code=503, detail=f"Configure {provider.upper()} OAuth credentials first")
    state = secrets.token_urlsafe(32)
    # State is returned for the client to retain; production callback must validate it against shared storage.
    params = {"client_id": client_id, "redirect_uri": redirect_uri, "response_type": "code", "scope": scopes, "state": state}
    if provider == "tiktok": params["client_key"] = client_id
    return {"authorization_url": endpoint + "?" + urlencode(params), "state": state, "note": "OAuth callback/token exchange is not enabled until provider credentials and persistent state storage are configured."}
