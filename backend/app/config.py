from __future__ import annotations

import os
from dataclasses import dataclass, field


@dataclass(frozen=True)
class Settings:
    psx_base_url: str = os.getenv("PSX_BASE_URL", "https://dps.psx.com.pk")
    sqlite_path: str = os.getenv("SQLITE_CACHE_PATH", "/tmp/psx_screener_cache.db")
    request_timeout_sec: float = float(os.getenv("PSX_TIMEOUT_SEC", "15.0"))
    polite_delay_min_sec: float = float(os.getenv("PSX_POLITE_DELAY_MIN", "0.35"))
    polite_delay_max_sec: float = float(os.getenv("PSX_POLITE_DELAY_MAX", "0.75"))
    market_watch_ttl_open_sec: int = int(os.getenv("MARKET_WATCH_TTL_OPEN_SEC", "45"))
    market_watch_ttl_closed_sec: int = int(os.getenv("MARKET_WATCH_TTL_CLOSED_SEC", "900"))
    company_cache_ttl_sec: int = int(os.getenv("COMPANY_CACHE_TTL_SEC", "86400"))
    history_cache_ttl_sec: int = int(os.getenv("HISTORY_CACHE_TTL_SEC", "43200"))

    min_price_pkr: float = 20.0
    min_volume: int = 250_000
    max_candidates_to_enrich: int = int(os.getenv("MAX_CANDIDATES_TO_ENRICH", "20"))
    upper_lock_skip_ratio: float = 0.985
    history_lookback_days: int = 90
    min_history_bars: int = 55

    excluded_status_keywords: tuple[str, ...] = (
        "DEFAULTER",
        "NON-COMPLIANT",
        "NON COMPLIANT",
        "SUSPENDED",
        "DELISTED",
    )

    # Curated KMI-30 constituent fallback symbols in case Market Watch row omits index tags
    kmi30_fallback_symbols: frozenset[str] = field(
        default_factory=lambda: frozenset(
            {
                "OGDC",
                "PPL",
                "MARI",
                "POL",
                "HUBC",
                "KEL",
                "KAPCO",
                "ENGRO",
                "EFERT",
                "FFC",
                "LUCK",
                "DGKC",
                "MLCF",
                "CHCC",
                "PIOC",
                "FCCL",
                "KOHC",
                "PSO",
                "SNGP",
                "SSGC",
                "ATRL",
                "PRL",
                "SYS",
                "AVN",
                "TRG",
                "MEBL",
                "FABL",
                "INIL",
                "MUGHAL",
                "ISL",
                "SEARL",
                "GLAXO",
                "HCAR",
                "INDU",
                "MTL",
                "UNITY",
                "CNERGY",
                "PAEL",
                "TGL",
                "GHNI",
                "SAZEW",
            }
        )
    )


settings = Settings()
