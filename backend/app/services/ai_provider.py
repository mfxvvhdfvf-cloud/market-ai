import httpx
from app.config import settings

class AIConfigurationError(Exception):
    pass

def generate_marketing_content(*, business_name: str, industry: str, platform: str, objective: str, tone: str, language: str) -> str:
    """OpenAI-compatible chat-completions adapter. Configure credentials; never returns fabricated content."""
    if not (settings.ai_api_key and settings.ai_base_url and settings.ai_model):
        raise AIConfigurationError("AI provider is not configured. Set AI_API_KEY, AI_BASE_URL and AI_MODEL.")
    prompt = (
        "Create one marketing post. Do not invent prices, product claims or statistics. "
        f"Business: {business_name}. Industry: {industry}. Platform: {platform}. "
        f"Objective: {objective}. Tone: {tone}. Language: {language}. "
        "Return only the post copy and a short CTA."
    )
    url = settings.ai_base_url.rstrip("/") + "/chat/completions"
    response = httpx.post(url, headers={"Authorization": f"Bearer {settings.ai_api_key}"}, json={"model": settings.ai_model, "messages": [{"role": "user", "content": prompt}], "temperature": 0.7}, timeout=60.0)
    response.raise_for_status()
    payload = response.json()
    return payload["choices"][0]["message"]["content"]
