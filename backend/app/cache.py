from __future__ import annotations

import json
import time
from dataclasses import dataclass
from typing import Any

import aiosqlite


@dataclass(frozen=True)
class HistoricalBar:
    trade_date: str  # YYYY-MM-DD
    open_price: float
    high_price: float
    low_price: float
    close_price: float
    volume: int


@dataclass(frozen=True)
class CompanyProfile:
    symbol: str
    company_name: str
    sector: str
    week_52_low: float | None
    week_52_high: float | None
    is_shariah: bool
    is_defaulter: bool
    fetched_at: float


class SqliteCache:
    def __init__(self, db_path: str) -> None:
        self.db_path = db_path
        self._conn: aiosqlite.Connection | None = None

    async def initialize(self) -> None:
        self._conn = await aiosqlite.connect(self.db_path)
        await self._conn.execute("PRAGMA journal_mode=WAL;")
        await self._conn.execute("PRAGMA synchronous=NORMAL;")
        await self._conn.execute(
            """
            CREATE TABLE IF NOT EXISTS market_watch_cache (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                payload_json TEXT NOT NULL,
                fetched_at REAL NOT NULL
            );
            """
        )
        await self._conn.execute(
            """
            CREATE TABLE IF NOT EXISTS company_profiles (
                symbol TEXT PRIMARY KEY,
                company_name TEXT NOT NULL,
                sector TEXT NOT NULL,
                week_52_low REAL,
                week_52_high REAL,
                is_shariah INTEGER NOT NULL,
                is_defaulter INTEGER NOT NULL,
                fetched_at REAL NOT NULL
            );
            """
        )
        await self._conn.execute(
            """
            CREATE TABLE IF NOT EXISTS daily_history (
                symbol TEXT NOT NULL,
                trade_date TEXT NOT NULL,
                open_price REAL NOT NULL,
                high_price REAL NOT NULL,
                low_price REAL NOT NULL,
                close_price REAL NOT NULL,
                volume INTEGER NOT NULL,
                fetched_at REAL NOT NULL,
                PRIMARY KEY (symbol, trade_date)
            );
            """
        )
        await self._conn.execute(
            """
            CREATE TABLE IF NOT EXISTS history_fetch_meta (
                symbol TEXT PRIMARY KEY,
                fetched_at REAL NOT NULL
            );
            """
        )
        await self._conn.commit()

    async def close(self) -> None:
        if self._conn is not None:
            await self._conn.close()
            self._conn = None

    def _require_conn(self) -> aiosqlite.Connection:
        if self._conn is None:
            raise RuntimeError("SqliteCache.initialize() must be called before use.")
        return self._conn

    async def get_market_watch(self, max_age_sec: int) -> list[dict[str, Any]] | None:
        conn = self._require_conn()
        async with conn.execute(
            "SELECT payload_json, fetched_at FROM market_watch_cache WHERE id = 1"
        ) as cursor:
            row = await cursor.fetchone()
        if not row:
            return None
        payload_json, fetched_at = row
        if (time.time() - float(fetched_at)) > max_age_sec:
            return None
        return json.loads(payload_json)

    async def get_market_watch_stale(self) -> list[dict[str, Any]] | None:
        conn = self._require_conn()
        async with conn.execute(
            "SELECT payload_json FROM market_watch_cache WHERE id = 1"
        ) as cursor:
            row = await cursor.fetchone()
        if not row:
            return None
        return json.loads(row[0])

    async def save_market_watch(self, rows: list[dict[str, Any]]) -> None:
        conn = self._require_conn()
        await conn.execute(
            """
            INSERT INTO market_watch_cache (id, payload_json, fetched_at)
            VALUES (1, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                payload_json = excluded.payload_json,
                fetched_at = excluded.fetched_at
            """,
            (json.dumps(rows), time.time()),
        )
        await conn.commit()

    async def get_company_profile(self, symbol: str, max_age_sec: int) -> CompanyProfile | None:
        conn = self._require_conn()
        async with conn.execute(
            """
            SELECT symbol, company_name, sector, week_52_low, week_52_high,
                   is_shariah, is_defaulter, fetched_at
            FROM company_profiles
            WHERE symbol = ?
            """,
            (symbol,),
        ) as cursor:
            row = await cursor.fetchone()
        if not row:
            return None
        if (time.time() - float(row[7])) > max_age_sec:
            return None
        return CompanyProfile(
            symbol=row[0],
            company_name=row[1],
            sector=row[2],
            week_52_low=row[3],
            week_52_high=row[4],
            is_shariah=bool(row[5]),
            is_defaulter=bool(row[6]),
            fetched_at=float(row[7]),
        )

    async def save_company_profile(self, profile: CompanyProfile) -> None:
        conn = self._require_conn()
        await conn.execute(
            """
            INSERT INTO company_profiles (
                symbol, company_name, sector, week_52_low, week_52_high,
                is_shariah, is_defaulter, fetched_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(symbol) DO UPDATE SET
                company_name = excluded.company_name,
                sector = excluded.sector,
                week_52_low = excluded.week_52_low,
                week_52_high = excluded.week_52_high,
                is_shariah = excluded.is_shariah,
                is_defaulter = excluded.is_defaulter,
                fetched_at = excluded.fetched_at
            """,
            (
                profile.symbol,
                profile.company_name,
                profile.sector,
                profile.week_52_low,
                profile.week_52_high,
                int(profile.is_shariah),
                int(profile.is_defaulter),
                profile.fetched_at,
            ),
        )
        await conn.commit()

    async def get_daily_history(
        self, symbol: str, max_age_sec: int, min_bars: int = 55
    ) -> list[HistoricalBar] | None:
        conn = self._require_conn()
        async with conn.execute(
            "SELECT fetched_at FROM history_fetch_meta WHERE symbol = ?",
            (symbol,),
        ) as meta_cursor:
            meta_row = await meta_cursor.fetchone()
        if not meta_row or (time.time() - float(meta_row[0])) > max_age_sec:
            return None

        async with conn.execute(
            """
            SELECT trade_date, open_price, high_price, low_price, close_price, volume
            FROM daily_history
            WHERE symbol = ?
            ORDER BY trade_date ASC
            """,
            (symbol,),
        ) as cursor:
            rows = await cursor.fetchall()
        if len(rows) < min_bars:
            return None
        return [
            HistoricalBar(
                trade_date=r[0],
                open_price=float(r[1]),
                high_price=float(r[2]),
                low_price=float(r[3]),
                close_price=float(r[4]),
                volume=int(r[5]),
            )
            for r in rows
        ]

    async def save_daily_history(self, symbol: str, bars: list[HistoricalBar]) -> None:
        conn = self._require_conn()
        now = time.time()
        await conn.executemany(
            """
            INSERT INTO daily_history (
                symbol, trade_date, open_price, high_price, low_price, close_price, volume, fetched_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(symbol, trade_date) DO UPDATE SET
                open_price = excluded.open_price,
                high_price = excluded.high_price,
                low_price = excluded.low_price,
                close_price = excluded.close_price,
                volume = excluded.volume,
                fetched_at = excluded.fetched_at
            """,
            [
                (
                    symbol,
                    b.trade_date,
                    b.open_price,
                    b.high_price,
                    b.low_price,
                    b.close_price,
                    b.volume,
                    now,
                )
                for b in bars
            ],
        )
        await conn.execute(
            """
            INSERT INTO history_fetch_meta (symbol, fetched_at)
            VALUES (?, ?)
            ON CONFLICT(symbol) DO UPDATE SET fetched_at = excluded.fetched_at
            """,
            (symbol, now),
        )
        await conn.commit()
