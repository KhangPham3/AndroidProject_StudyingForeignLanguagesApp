from datetime import date, datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, EmailStr, Field, field_validator, model_validator

from app.models.enums import UserRole
from app.schemas.assignment import AssignmentOut


def compute_age_from_birth_date(birth_date: date | None) -> int | None:
    if birth_date is None:
        return None
    today = date.today()
    years = today.year - birth_date.year - ((today.month, today.day) < (birth_date.month, birth_date.day))
    return years


def capitalize_each_word(name: str) -> str:
    words = name.strip().split()
    return " ".join((w[0].upper() + w[1:].lower()) if w else "" for w in words)


def parse_csv_codes(raw: str | None) -> list[str]:
    if not raw:
        return []
    result: list[str] = []
    for part in raw.split(","):
        cleaned = part.strip().upper()
        if cleaned and cleaned not in result:
            result.append(cleaned)
    return result


class RegisterRequest(BaseModel):
    username: str = Field(min_length=3, max_length=32, pattern=r"^[A-Za-z0-9_.-]+$")
    email: EmailStr
    password: str = Field(min_length=6, max_length=72)
    full_name: str = Field(min_length=1, max_length=255)
    current_level: str = Field(default="A1", max_length=50)
    birth_date: date | None = None
    age: int | None = Field(default=None, ge=6, le=120)
    gender: str | None = Field(default=None, max_length=20)
    occupation: str | None = Field(default=None, max_length=50)
    target_level: str = Field(default="B2", max_length=100)
    learning_goal: str | None = Field(default=None, max_length=255)

    @field_validator("full_name")
    @classmethod
    def validate_register_full_name(cls, value: str) -> str:
        normalized = capitalize_each_word(value)
        if not normalized:
            raise ValueError("Họ và tên không được để trống.")
        return normalized

    @field_validator("current_level")
    @classmethod
    def validate_register_cefr_level(cls, value: str) -> str:
        normalized = (value or "A1").strip().upper()
        if normalized not in ("A1", "A2", "B1", "B2", "C1", "C2"):
            raise ValueError("current_level phải thuộc tập CEFR: A1, A2, B1, B2, C1, C2.")
        return normalized

    @field_validator("password")
    @classmethod
    def validate_password_utf8_bytes(cls, value: str) -> str:
        if len(value.encode("utf-8")) > 72:
            raise ValueError("Mật khẩu không được vượt quá 72 byte (UTF-8).")
        return value


class LoginRequest(BaseModel):
    username: str | None = Field(default=None, min_length=1, max_length=255)
    email: str | None = Field(default=None, min_length=1, max_length=255)
    password: str = Field(min_length=1, max_length=128)

    @model_validator(mode="after")
    def validate_identifier(self) -> "LoginRequest":
        ident = (self.username or self.email or "").strip()
        if not ident:
            raise ValueError("Vui lòng nhập tên đăng nhập hoặc email.")
        return self

    @property
    def login_identifier(self) -> str:
        return (self.username or self.email or "").strip().lower()


class UserProfileUpdateRequest(BaseModel):
    full_name: str | None = Field(default=None, min_length=2, max_length=255)
    birth_date: date | None = None
    age: int | None = Field(default=None, ge=6, le=120)
    gender: str | None = Field(default=None, max_length=20)
    occupation: str | None = Field(default=None, max_length=50)
    target_level: str | None = Field(default=None, max_length=100)
    target_levels: list[str] | None = None
    learning_goal: str | None = Field(default=None, max_length=255)
    learning_goals: list[str] | None = None

    @field_validator("full_name")
    @classmethod
    def validate_profile_full_name(cls, value: str | None) -> str | None:
        if value is None:
            return None
        normalized = capitalize_each_word(value)
        if len(normalized) < 2:
            raise ValueError("Họ và tên phải có ít nhất 2 ký tự.")
        return normalized


class UserOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    user_id: UUID
    username: str
    email: str
    full_name: str
    birth_date: date | None = None
    age: int | None = None
    gender: str | None = None
    occupation: str | None = None
    target_level: str = "B2"
    target_levels: list[str] = Field(default_factory=list)
    learning_goal: str | None = None
    learning_goals: list[str] = Field(default_factory=list)
    role: UserRole
    current_level: str
    fcm_token: str | None = None
    is_active: bool
    created_at: datetime

    @model_validator(mode="after")
    def populate_derived_fields(self) -> "UserOut":
        if self.birth_date is not None:
            computed = compute_age_from_birth_date(self.birth_date)
            if computed is not None and 0 <= computed <= 150:
                self.age = computed
        if not self.target_levels:
            parsed_targets = parse_csv_codes(self.target_level)
            self.target_levels = parsed_targets if parsed_targets else ["B2"]
        if not self.learning_goals:
            self.learning_goals = parse_csv_codes(self.learning_goal)
        return self


class UserRecommendationsOut(BaseModel):
    current_level: str
    target_level: str
    target_levels: list[str] = Field(default_factory=list)
    occupation: str | None = None
    learning_goal: str | None = None
    learning_goals: list[str] = Field(default_factory=list)
    target_gap_steps: int
    focus_topics: list[str]
    ai_roadmap_summary: str
    recommended_assignment_ids: list[str]
    recommended_assignments: list[AssignmentOut]


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserOut


class FcmTokenUpdateRequest(BaseModel):
    fcm_token: str = Field(min_length=1)


class ForgotPasswordRequest(BaseModel):
    email: EmailStr


class VerifyOtpRequest(BaseModel):
    email: EmailStr
    otp: str = Field(min_length=6, max_length=6, pattern=r"^\d{6}$")


class ResetPasswordRequest(BaseModel):
    email: EmailStr
    otp: str = Field(min_length=6, max_length=6, pattern=r"^\d{6}$")
    new_password: str = Field(min_length=6, max_length=72)

    @field_validator("new_password")
    @classmethod
    def validate_new_password_utf8_bytes(cls, value: str) -> str:
        if len(value.encode("utf-8")) > 72:
            raise ValueError("Mật khẩu không được vượt quá 72 byte (UTF-8).")
        return value


class MessageResponse(BaseModel):
    message: str


class UserAdminCreateRequest(BaseModel):
    username: str = Field(min_length=3, max_length=32, pattern=r"^[A-Za-z0-9_.-]+$")
    email: EmailStr
    password: str = Field(min_length=6, max_length=72)
    full_name: str = Field(min_length=2, max_length=255)
    role: UserRole = UserRole.LEARNER
    current_level: str = Field(default="A1", max_length=50)
    birth_date: date | None = None
    gender: str | None = Field(default=None, max_length=20)
    is_active: bool = True

    @field_validator("full_name")
    @classmethod
    def validate_register_full_name(cls, value: str) -> str:
        normalized = capitalize_each_word(value)
        if not normalized:
            raise ValueError("Họ và tên không được để trống.")
        return normalized

    @field_validator("current_level")
    @classmethod
    def validate_register_cefr_level(cls, value: str) -> str:
        normalized = (value or "A1").strip().upper()
        if normalized not in ("A1", "A2", "B1", "B2", "C1", "C2"):
            raise ValueError("current_level phải thuộc tập CEFR: A1, A2, B1, B2, C1, C2.")
        return normalized

    @field_validator("password")
    @classmethod
    def validate_admin_create_password_utf8_bytes(cls, value: str) -> str:
        if len(value.encode("utf-8")) > 72:
            raise ValueError("Mật khẩu không được vượt quá 72 byte (UTF-8).")
        return value

    @field_validator("full_name")
    @classmethod
    def validate_admin_create_full_name(cls, value: str) -> str:
        normalized = capitalize_each_word(value)
        if len(normalized) < 2:
            raise ValueError("Họ và tên phải có ít nhất 2 ký tự.")
        return normalized

    @field_validator("current_level")
    @classmethod
    def validate_admin_create_cefr_level(cls, value: str) -> str:
        normalized = value.strip().upper()
        if normalized not in ("A1", "A2", "B1", "B2", "C1", "C2"):
            raise ValueError("current_level phải thuộc tập CEFR: A1, A2, B1, B2, C1, C2.")
        return normalized


class UserAdminUpdateRequest(BaseModel):
    username: str | None = Field(default=None, min_length=3, max_length=32, pattern=r"^[A-Za-z0-9_.-]+$")
    email: EmailStr | None = None
    password: str | None = Field(default=None, min_length=6, max_length=72)
    full_name: str | None = Field(default=None, min_length=2, max_length=255)
    role: UserRole | None = None
    is_active: bool | None = None
    current_level: str | None = Field(default=None, max_length=50)
    birth_date: date | None = None
    gender: str | None = Field(default=None, max_length=20)

    @field_validator("full_name")
    @classmethod
    def validate_register_full_name(cls, value: str) -> str:
        normalized = capitalize_each_word(value)
        if not normalized:
            raise ValueError("Họ và tên không được để trống.")
        return normalized

    @field_validator("current_level")
    @classmethod
    def validate_register_cefr_level(cls, value: str) -> str:
        normalized = (value or "A1").strip().upper()
        if normalized not in ("A1", "A2", "B1", "B2", "C1", "C2"):
            raise ValueError("current_level phải thuộc tập CEFR: A1, A2, B1, B2, C1, C2.")
        return normalized

    @field_validator("password")
    @classmethod
    def validate_admin_update_password_utf8_bytes(cls, value: str | None) -> str | None:
        if value is None:
            return None
        if len(value.encode("utf-8")) > 72:
            raise ValueError("Mật khẩu không được vượt quá 72 byte (UTF-8).")
        return value

    @field_validator("full_name")
    @classmethod
    def validate_and_capitalize_full_name(cls, value: str | None) -> str | None:
        if value is None:
            return None
        normalized = capitalize_each_word(value)
        if len(normalized) < 2:
            raise ValueError("Họ và tên phải có ít nhất 2 ký tự.")
        return normalized

    @field_validator("current_level")
    @classmethod
    def validate_cefr_level(cls, value: str | None) -> str | None:
        if value is None:
            return None
        normalized = value.strip().upper()
        if normalized not in ("A1", "A2", "B1", "B2", "C1", "C2"):
            raise ValueError("current_level phải thuộc tập CEFR: A1, A2, B1, B2, C1, C2.")
        return normalized
