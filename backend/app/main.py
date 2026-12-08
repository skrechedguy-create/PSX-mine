from __future__ import annotations

import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI, Query
from fastapi.middleware.cors import CORSMiddleware

from app.cache import SqliteCache
from app.config import settings
from app.market_hours import get_market_status
from app.models import HealthResponse, RecommendationsResponse
from app.scraper import PsxScraper
from app.screener import ScreenerService

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
)

cache = SqliteCache(settings.sqlite_path)
scraper = PsxScraper(cache)
screener_service = ScreenerService(scraper)


@asynccontextmanager
async def lifespan(_: FastAPI):
    await cache.initialize()
    try:
        yield
    finally:
        await scraper.close()
        await cache.close()


app = FastAPI(
    title="PSX Intraday Stock Screener API",
    version="1.0.0",
    description="Quantitative PSX (Pakistan Stock Exchange) intraday stock screener with technical scoring and circuit breaker clamping.",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["GET"],
    allow_headers=["*"],
)


@app.get("/health", response_model=HealthResponse)
async def health() -> HealthResponse:
    return HealthResponse(
        status="ok",
        market_status=get_market_status(),
        cache_path=settings.sqlite_path,
    )


@app.get("/api/v1/recommendations", response_model=RecommendationsResponse)
async def get_recommendations(
    shariah_only: bool = Query(default=False, description="Filter for KMI-30 Shariah-compliant stocks"),
    limit: int = Query(default=3, ge=1, le=20, description="Number of top ranked picks to return"),
    strict_hours: bool = Query(default=False, description="Return empty picks when PSX market is closed"),
) -> RecommendationsResponse:
    return await screener_service.get_recommendations(
        shariah_only=shariah_only,
        limit=limit,
        strict_hours=strict_hours,
    )
