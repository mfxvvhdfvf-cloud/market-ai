from pydantic import BaseModel, EmailStr, Field, ConfigDict
from typing import Literal

class RegisterIn(BaseModel):
    email: EmailStr
    full_name: str = Field(min_length=2, max_length=160)
    password: str = Field(min_length=10, max_length=128)

class LoginIn(BaseModel):
    email: EmailStr
    password: str = Field(min_length=1, max_length=128)

class UserOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: str
    email: EmailStr
    full_name: str
    is_active: bool

class TokenOut(BaseModel):
    access_token: str
    token_type: str = "bearer"
    expires_in: int
    user: UserOut

class BusinessCreate(BaseModel):
    name: str = Field(min_length=2, max_length=180)
    industry: str = Field(min_length=2, max_length=100)
    country: str = Field(min_length=2, max_length=100)
    preferred_language: Literal["ar", "en"] = "ar"

class BusinessOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: str
    name: str
    industry: str
    country: str
    preferred_language: str

class ContentGenerateIn(BaseModel):
    business_id: str
    platform: Literal["instagram", "facebook", "tiktok", "linkedin", "youtube"]
    objective: str = Field(min_length=3, max_length=500)
    tone: str = Field(default="professional", max_length=60)
    language: Literal["ar", "en"] = "ar"


class PasswordResetRequestIn(BaseModel):
    email: EmailStr

class PasswordResetConfirmIn(BaseModel):
    token: str = Field(min_length=20, max_length=4096)
    new_password: str = Field(min_length=10, max_length=128)


class UserProfileUpdate(BaseModel):
    full_name: str = Field(min_length=2, max_length=160)


class BusinessUpdate(BaseModel):
    name: str = Field(min_length=2, max_length=180)
    industry: str = Field(min_length=2, max_length=100)
    country: str = Field(min_length=2, max_length=100)
    preferred_language: Literal["ar", "en"] = "ar"
