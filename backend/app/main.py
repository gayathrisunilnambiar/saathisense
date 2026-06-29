from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from contextlib import asynccontextmanager
from .core.firebase import init_firebase
from .api import signals, scores, alerts, webhook
import logging

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("Initialising Firebase...")
    init_firebase()
    logger.info("Firebase ready.")
    yield
    logger.info("Shutting down SaathiSense backend.")


app = FastAPI(
    title="SaathiSense API",
    description="Passive mental wellness monitoring backend",
    version="1.0.0",
    lifespan=lifespan
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],  # Restrict in production
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(signals.router)
app.include_router(scores.router)
app.include_router(alerts.router)
app.include_router(webhook.router)


@app.get("/health")
async def health_check():
    return {"status": "ok", "service": "saathisense"}
