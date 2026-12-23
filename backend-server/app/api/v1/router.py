from fastapi import APIRouter

from app.api.v1 import admin, assignments, auth, placement, study, submissions

api_router = APIRouter()
api_router.include_router(auth.router)
api_router.include_router(study.router)
api_router.include_router(assignments.router)
api_router.include_router(submissions.router)
api_router.include_router(placement.router)
api_router.include_router(admin.router)
