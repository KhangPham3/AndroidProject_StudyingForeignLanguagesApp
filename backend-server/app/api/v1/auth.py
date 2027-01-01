from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, status
from sqlalchemy import func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import get_current_user
from app.core.rate_limit import rate_limit
from app.core.security import create_access_token, hash_password, verify_password
from app.models.enums import UserRole
from app.models.models import User
from app.schemas.auth import (
    FcmTokenUpdateRequest,
    ForgotPasswordRequest,
    LoginRequest,
    MessageResponse,
    RegisterRequest,
    ResetPasswordRequest,
    TokenResponse,
    UserOut,
    UserProfileUpdateRequest,
    UserRecommendationsOut,
    VerifyOtpRequest,
    capitalize_each_word,
    compute_age_from_birth_date,
    parse_csv_codes,
)
from app.services.auth_service import request_password_reset, reset_password_with_otp, verify_reset_otp
from app.services.email_service import send_reset_otp_email
from app.services.placement_service import CEFR_ORDER, build_personalized_recommendations

router = APIRouter(tags=["Auth & Users"])


@router.post(
    "/auth/register",
    response_model=UserOut,
    status_code=status.HTTP_201_CREATED,
    dependencies=[Depends(rate_limit("auth_register", limit=15, window_seconds=60))],
)
async def register_learner(payload: RegisterRequest, db: AsyncSession = Depends(get_db)) -> User:
    """Register a new LEARNER account with username, email, full name, password, and optional profile."""
    username = payload.username.strip().lower()
    email = str(payload.email).strip().lower()

    existing_username = await db.execute(select(User).where(func.lower(User.username) == username))
    if existing_username.scalar_one_or_none() is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Tên đăng nhập đã tồn tại",
        )

    existing_email = await db.execute(select(User).where(func.lower(User.email) == email))
    if existing_email.scalar_one_or_none() is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Email đã được đăng ký",
        )

    target_levels = [lv for lv in parse_csv_codes(payload.target_level) if lv in CEFR_ORDER]
    target_levels_sorted = sorted(set(target_levels), key=lambda lv: CEFR_ORDER.index(lv))
    target_lvl_str = ",".join(target_levels_sorted) if target_levels_sorted else "B2"

    learning_goals_list = parse_csv_codes(payload.learning_goal)
    learning_goal_str = ",".join(learning_goals_list) if learning_goals_list else None

    computed_age = None
    if payload.birth_date is not None:
        computed_age = compute_age_from_birth_date(payload.birth_date)
        if computed_age is None or computed_age < 6 or computed_age > 120:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail="Ngày sinh không hợp lệ (tuổi từ 6 đến 120)",
            )
    elif payload.age is not None:
        computed_age = payload.age

    user = User(
        username=username,
        email=email,
        password_hash=hash_password(payload.password),
        full_name=capitalize_each_word(payload.full_name),
        birth_date=payload.birth_date,
        age=computed_age,
        gender=payload.gender.strip().upper() if payload.gender else None,
        occupation=payload.occupation.strip().upper() if payload.occupation else None,
        target_level=target_lvl_str,
        learning_goal=learning_goal_str,
        role=UserRole.LEARNER,
        current_level=(payload.current_level or "A1").strip().upper(),
        is_active=True,
    )
    db.add(user)
    try:
        await db.commit()
    except IntegrityError:
        await db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Tên đăng nhập hoặc email đã tồn tại",
        )
    await db.refresh(user)
    return user


@router.post(
    "/auth/login",
    response_model=TokenResponse,
    dependencies=[Depends(rate_limit("auth_login", limit=30, window_seconds=60))],
)
async def login(payload: LoginRequest, db: AsyncSession = Depends(get_db)) -> TokenResponse:
    """Authenticate user by username (primary) or email (fallback) and issue JWT access token."""
    ident = payload.login_identifier
    res = await db.execute(
        select(User).where(
            or_(
                func.lower(User.username) == ident,
                func.lower(User.email) == ident,
            )
        )
    )
    user = res.scalar_one_or_none()
    if user is None or not verify_password(payload.password, user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Tên đăng nhập/email hoặc mật khẩu không đúng",
        )
    if not user.is_active:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Tài khoản đã bị vô hiệu hóa",
        )

    token = create_access_token(subject=str(user.user_id), role=user.role.value)
    return TokenResponse(
        access_token=token,
        token_type="bearer",
        user=UserOut.model_validate(user),
    )


@router.post(
    "/auth/forgot-password",
    response_model=MessageResponse,
    dependencies=[Depends(rate_limit("auth_forgot_password", limit=10, window_seconds=60))],
)
async def forgot_password(
    payload: ForgotPasswordRequest,
    background_tasks: BackgroundTasks,
    db: AsyncSession = Depends(get_db),
) -> MessageResponse:
    """Verify email exists, issue a 6-digit reset OTP in Redis (TTL 300s), and send via Gmail API."""
    otp, norm_email = await request_password_reset(db=db, email=str(payload.email))
    background_tasks.add_task(send_reset_otp_email, norm_email, otp)
    return MessageResponse(
        message="Mã OTP 6 chữ số đã được gửi tới email của bạn (hiệu lực 5 phút)."
    )


@router.post(
    "/auth/verify-otp",
    response_model=MessageResponse,
    dependencies=[Depends(rate_limit("auth_verify_otp", limit=15, window_seconds=60))],
)
async def verify_otp(payload: VerifyOtpRequest) -> MessageResponse:
    """Verify 6-digit reset OTP in Redis without deleting it so step 3 can set the new password."""
    await verify_reset_otp(email=str(payload.email), otp=payload.otp)
    return MessageResponse(message="Xác thực mã OTP thành công. Vui lòng nhập mật khẩu mới.")


@router.post(
    "/auth/reset-password",
    response_model=MessageResponse,
    dependencies=[Depends(rate_limit("auth_reset_password", limit=10, window_seconds=60))],
)
async def reset_password(
    payload: ResetPasswordRequest,
    db: AsyncSession = Depends(get_db),
) -> MessageResponse:
    """Verify 6-digit OTP from Redis and reset user password with Bcrypt."""
    await reset_password_with_otp(
        db=db,
        email=str(payload.email),
        otp=payload.otp,
        new_password=payload.new_password,
    )
    return MessageResponse(
        message="Đặt lại mật khẩu thành công. Bạn có thể đăng nhập bằng mật khẩu mới."
    )


@router.get("/auth/me", response_model=UserOut)
async def get_me(current_user: User = Depends(get_current_user)) -> User:
    """Return the authenticated user's profile."""
    return current_user


@router.put("/users/profile", response_model=UserOut)
async def update_profile(
    payload: UserProfileUpdateRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> User:
    """Update the authenticated user's profile for AI personalization."""
    if payload.full_name is not None:
        normalized_name = capitalize_each_word(payload.full_name)
        if normalized_name != current_user.full_name:
            if current_user.role != UserRole.ADMIN:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="Chỉ quản trị viên (Admin) mới có thể thay đổi họ và tên.",
                )
            current_user.full_name = normalized_name

    if "birth_date" in payload.model_fields_set:
        if payload.birth_date is None:
            current_user.birth_date = None
            current_user.age = None
        else:
            computed_age = compute_age_from_birth_date(payload.birth_date)
            if computed_age is None or computed_age < 6 or computed_age > 120:
                raise HTTPException(
                    status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                    detail="Ngày sinh không hợp lệ (tuổi từ 6 đến 120)",
                )
            current_user.birth_date = payload.birth_date
            current_user.age = computed_age
    elif "age" in payload.model_fields_set:
        current_user.age = payload.age

    if "gender" in payload.model_fields_set:
        current_user.gender = payload.gender.strip().upper() if payload.gender else None
    if "occupation" in payload.model_fields_set:
        current_user.occupation = payload.occupation.strip().upper() if payload.occupation else None

    if payload.target_levels is not None or payload.target_level is not None:
        raw_targets = (
            payload.target_levels
            if payload.target_levels is not None
            else parse_csv_codes(payload.target_level)
        )
        valid_targets = sorted(
            {t.strip().upper() for t in raw_targets if t and t.strip().upper() in CEFR_ORDER},
            key=lambda lv: CEFR_ORDER.index(lv),
        )
        if not valid_targets:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail="target_levels phải chứa ít nhất 1 mức thuộc A1, A2, B1, B2, C1, C2",
            )
        current_user.target_level = ",".join(valid_targets)

    if payload.learning_goals is not None or "learning_goal" in payload.model_fields_set:
        raw_goals = (
            payload.learning_goals
            if payload.learning_goals is not None
            else parse_csv_codes(payload.learning_goal)
        )
        dedup_goals: list[str] = []
        for g in raw_goals:
            cg = (g or "").strip().upper()
            if cg and cg not in dedup_goals:
                dedup_goals.append(cg)
        current_user.learning_goal = ",".join(dedup_goals) if dedup_goals else None

    await db.commit()
    await db.refresh(current_user)
    return current_user


@router.get("/users/recommendations", response_model=UserRecommendationsOut)
async def get_user_recommendations(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> UserRecommendationsOut:
    """Return AI-personalized learning roadmap and assignment recommendations from profile & test data."""
    return await build_personalized_recommendations(db=db, user=current_user)


@router.put("/users/fcm-token", response_model=UserOut)
async def update_fcm_token(
    payload: FcmTokenUpdateRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> User:
    """Update Firebase Cloud Messaging token for push notifications."""
    current_user.fcm_token = payload.fcm_token
    await db.commit()
    await db.refresh(current_user)
    return current_user
