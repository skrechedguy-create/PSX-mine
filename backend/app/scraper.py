from __future__ import annotations

import asyncio
import logging
import random
import re
import time
from dataclasses import dataclass
from datetime import datetime
from typing import Any

import httpx
from bs4 import BeautifulSoup

from app.cache import CompanyProfile, HistoricalBar, SqliteCache
from app.config import settings
from app.market_hours import PKT_TZ

logger = logging.getLogger(__name__)

_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/129.0.0.0 Safari/537.36"
)


@dataclass(frozen=True)
class MarketWatchRow:
    symbol: str
    company_name: str
    sector: str
    listed_in: str
    ldcp: float
    open_price: float
    high_price: float
    low_price: float
    current_price: float
    change_pkr: float
    change_pct: float
    volume: int
    is_shariah: bool
    is_defaulter: bool


def _clean_number(raw: str | None) -> float | None:
    if not raw:
        return None
    cleaned = raw.strip().replace(",", "").replace("%", "").replace("PKR", "").strip()
    if cleaned in ("", "-", "--", "N/A", "NA"):
        return None
    try:
        return float(cleaned)
    except ValueError:
        match = re.search(r"-?\d+(?:\.\d+)?", cleaned)
        return float(match.group(0)) if match else None


def _clean_int(raw: str | None) -> int:
    val = _clean_number(raw)
    return int(round(val)) if val is not None else 0


def _parse_trade_date(raw: str) -> str | None:
    text = raw.strip()
    for fmt in ("%b %d, %Y", "%B %d, %Y", "%Y-%m-%d", "%d-%b-%Y", "%d/%m/%Y", "%m/%d/%Y"):
        try:
            return datetime.strptime(text, fmt).strftime("%Y-%m-%d")
        except ValueError:
            continue
    return None


def _contains_defaulter_flag(text: str) -> bool:
    upper = text.upper()
    return any(kw in upper for kw in settings.excluded_status_keywords)


def _detect_shariah(symbol: str, listed_in: str, extra_text: str = "") -> bool:
    upper_indices = f"{listed_in} {extra_text}".upper()
    if "KMI30" in upper_indices or "KMI-30" in upper_indices or "SHARIAH" in upper_indices:
        return True
    return symbol.upper() in settings.kmi30_fallback_symbols


class PsxScraper:
    def __init__(self, cache: SqliteCache) -> None:
        self.cache = cache
        self._client = httpx.AsyncClient(
            base_url=settings.psx_base_url,
            timeout=httpx.Timeout(settings.request_timeout_sec),
            headers={
                "User-Agent": _USER_AGENT,
                "Accept": "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
                "Accept-Language": "en-US,en;q=0.9",
            },
            follow_redirects=True,
        )
        self._semaphore = asyncio.Semaphore(2)
        self._last_request_ts: float = 0.0
        self._rate_lock = asyncio.Lock()

    async def close(self) -> None:
        await self._client.aclose()

    async def _polite_get_or_post(
        self,
        method: str,
        path: str,
        data: dict[str, Any] | None = None,
        retries: int = 2,
    ) -> httpx.Response:
        async with self._semaphore:
            for attempt in range(retries + 1):
                async with self._rate_lock:
                    now = time.monotonic()
                    min_gap = random.uniform(
                        settings.polite_delay_min_sec,
                        settings.polite_delay_max_sec,
                    )
                    wait_for = min_gap - (now - self._last_request_ts)
                    if wait_for > 0:
                        await asyncio.sleep(wait_for)
                    self._last_request_ts = time.monotonic()

                try:
                    if method == "POST":
                        resp = await self._client.post(path, data=data)
                    else:
                        resp = await self._client.get(path)

                    if resp.status_code in (429, 500, 502, 503, 504) and attempt < retries:
                        await asyncio.sleep(1.0 * (2**attempt))
                        continue
                    resp.raise_for_status()
                    return resp
                except (httpx.HTTPError, httpx.TimeoutException) as exc:
                    if attempt >= retries:
                        raise exc
                    await asyncio.sleep(0.8 * (2**attempt))
            raise RuntimeError(f"Exhausted retries for {method} {path}")

    async def fetch_market_watch(self, is_market_open: bool) -> list[MarketWatchRow]:
        ttl = (
            settings.market_watch_ttl_open_sec
            if is_market_open
            else settings.market_watch_ttl_closed_sec
        )
        cached = await self.cache.get_market_watch(ttl)
        if cached is not None:
            return [MarketWatchRow(**item) for item in cached]

        try:
            resp = await self._polite_get_or_post("GET", "/market-watch")
            rows = self.parse_market_watch_html(resp.text)
            if rows:
                await self.cache.save_market_watch([row.__dict__ for row in rows])
                return rows
        except Exception as exc:
            logger.warning("Failed to fetch live market-watch: %s", exc)

        stale = await self.cache.get_market_watch_stale()
        if stale is not None:
            return [MarketWatchRow(**item) for item in stale]
        raise RuntimeError("Unable to fetch PSX market-watch and no cached snapshot exists.")

    @staticmethod
    def parse_market_watch_html(html: str) -> list[MarketWatchRow]:
        soup = BeautifulSoup(html, "html.parser")
        table = soup.find("table")
        if table is None:
            return []

        headers: list[str] = []
        thead = table.find("thead")
        if thead:
            headers = [th.get_text(" ", strip=True).upper() for th in thead.find_all(["th", "td"])]

        def find_col(*names: str) -> int | None:
            for idx, h in enumerate(headers):
                for name in names:
                    if name in h:
                        return idx
            return None

        idx_symbol = find_col("SYMBOL")
        idx_sector = find_col("SECTOR")
        idx_listed = find_col("LISTED")
        idx_ldcp = find_col("LDCP")
        idx_open = find_col("OPEN")
        idx_high = find_col("HIGH")
        idx_low = find_col("LOW")
        idx_current = find_col("CURRENT")
        idx_change = find_col("CHANGE")
        idx_change_pct = find_col("CHANGE (%)", "CHANGE%", "%")
        idx_volume = find_col("VOLUME")

        rows: list[MarketWatchRow] = []
        tbody = table.find("tbody") or table
        for tr in tbody.find_all("tr"):
            cells = tr.find_all("td")
            if len(cells) < 8:
                continue

            def cell_text(col_idx: int | None, fallback_idx: int) -> str:
                i = col_idx if col_idx is not None else fallback_idx
                if i < 0 or i >= len(cells):
                    return ""
                cell = cells[i]
                data_order = cell.get("data-order")
                if data_order is not None and str(data_order).strip() != "":
                    # Keep text for symbol/sector/listed, numeric data-order when appropriate
                    if i in (idx_symbol, idx_sector, idx_listed):
                        return cell.get_text(" ", strip=True)
                return cell.get_text(" ", strip=True)

            symbol_cell = cells[idx_symbol if idx_symbol is not None else 0]
            anchor = symbol_cell.find("a")
            symbol_raw = anchor.get_text(" ", strip=True) if anchor else symbol_cell.get_text(" ", strip=True)
            symbol = re.sub(r"[^A-Z0-9.\-]", "", symbol_raw.upper())
            if not symbol:
                continue

            company_name = symbol
            if anchor and anchor.get("data-tippy"):
                company_name = str(anchor.get("data-tippy")).strip()
            elif anchor and anchor.get("title"):
                company_name = str(anchor.get("title")).strip()

            sector = cell_text(idx_sector, 1)
            listed_in = cell_text(idx_listed, 2)

            ldcp = _clean_number(cell_text(idx_ldcp, 3)) or 0.0
            open_p = _clean_number(cell_text(idx_open, 4)) or ldcp
            high_p = _clean_number(cell_text(idx_high, 5)) or max(open_p, ldcp)
            low_p = _clean_number(cell_text(idx_low, 6)) or min(open_p, ldcp)
            current_p = _clean_number(cell_text(idx_current, 7)) or 0.0
            change_pkr = _clean_number(cell_text(idx_change, 8))
            change_pct = _clean_number(cell_text(idx_change_pct, 9))
            volume = _clean_int(cell_text(idx_volume, 10))

            if change_pkr is None and ldcp > 0:
                change_pkr = round(current_p - ldcp, 2)
            if change_pct is None and ldcp > 0:
                change_pct = round(((current_p - ldcp) / ldcp) * 100.0, 2)

            row_full_text = tr.get_text(" ", strip=True)
            row_classes = " ".join(tr.get("class") or [])
            is_defaulter = _contains_defaulter_flag(
                f"{symbol_raw} {company_name} {sector} {listed_in} {row_full_text} {row_classes}"
            )
            is_shariah = _detect_shariah(symbol, listed_in, row_full_text)

            rows.append(
                MarketWatchRow(
                    symbol=symbol,
                    company_name=company_name,
                    sector=sector,
                    listed_in=listed_in,
                    ldcp=ldcp,
                    open_price=open_p,
                    high_price=high_p,
                    low_price=low_p,
                    current_price=current_p,
                    change_pkr=change_pkr or 0.0,
                    change_pct=change_pct or 0.0,
                    volume=volume,
                    is_shariah=is_shariah,
                    is_defaulter=is_defaulter,
                )
            )
        return rows

    async def fetch_company_profile(self, symbol: str, fallback_row: MarketWatchRow) -> CompanyProfile:
        cached = await self.cache.get_company_profile(symbol, settings.company_cache_ttl_sec)
        if cached is not None:
            return cached

        company_name = fallback_row.company_name or symbol
        sector = fallback_row.sector
        week_52_low: float | None = None
        week_52_high: float | None = None
        is_shariah = fallback_row.is_shariah
        is_defaulter = fallback_row.is_defaulter

        try:
            resp = await self._polite_get_or_post("GET", f"/company/{symbol}")
            parsed = self.parse_company_html(resp.text, symbol)
            company_name = parsed["company_name"] or company_name
            sector = parsed["sector"] or sector
            week_52_low = parsed["week_52_low"]
            week_52_high = parsed["week_52_high"]
            is_shariah = is_shariah or parsed["is_shariah"]
            is_defaulter = is_defaulter or parsed["is_defaulter"]
        except Exception as exc:
            logger.warning("Failed to fetch /company/%s: %s", symbol, exc)

        profile = CompanyProfile(
            symbol=symbol,
            company_name=company_name,
            sector=sector,
            week_52_low=week_52_low,
            week_52_high=week_52_high,
            is_shariah=is_shariah,
            is_defaulter=is_defaulter,
            fetched_at=time.time(),
        )
        await self.cache.save_company_profile(profile)
        return profile

    @staticmethod
    def parse_company_html(html: str, symbol: str) -> dict[str, Any]:
        soup = BeautifulSoup(html, "html.parser")
        page_text = soup.get_text(" ", strip=True)

        name_el = soup.select_one(".quote__name, h1")
        company_name = name_el.get_text(" ", strip=True) if name_el else symbol

        sector_el = soup.select_one(".quote__sector")
        sector = sector_el.get_text(" ", strip=True) if sector_el else ""

        week_52_low: float | None = None
        week_52_high: float | None = None

        # PSX company stats blocks typically use .stats_item with .stats_label and .stats_value
        for item in soup.select(".stats_item, tr"):
            text = item.get_text(" ", strip=True)
            upper = text.upper()
            if "52" in upper and ("RANGE" in upper or "WEEK" in upper):
                nums = re.findall(r"\d[\d,]*\.\d+|\d[\d,]+", text.replace("52-Week", "").replace("52 Week", ""))
                cleaned = [float(n.replace(",", "")) for n in nums]
                if len(cleaned) >= 2:
                    lo, hi = min(cleaned[0], cleaned[1]), max(cleaned[0], cleaned[1])
                    if lo > 0:
                        week_52_low = lo
                        week_52_high = hi
                        break

        # Regex fallback over full page text
        if week_52_low is None or week_52_high is None:
            match = re.search(
                r"52[\s\-]*Week\s*Range[^\d]{0,30}([\d,]+\.\d+|[\d,]+)\s*[—\-–to]+\s*([\d,]+\.\d+|[\d,]+)",
                page_text,
                re.IGNORECASE,
            )
            if match:
                lo = _clean_number(match.group(1))
                hi = _clean_number(match.group(2))
                if lo and hi and lo > 0 and hi >= lo:
                    week_52_low, week_52_high = lo, hi

        is_shariah = _detect_shariah(symbol, "", page_text)
        is_defaulter = _contains_defaulter_flag(page_text)

        return {
            "company_name": company_name,
            "sector": sector,
            "week_52_low": week_52_low,
            "week_52_high": week_52_high,
            "is_shariah": is_shariah,
            "is_defaulter": is_defaulter,
        }

    async def fetch_historical_bars(
        self, symbol: str, min_bars: int = settings.min_history_bars
    ) -> list[HistoricalBar]:
        cached = await self.cache.get_daily_history(
            symbol, max_age_sec=settings.history_cache_ttl_sec, min_bars=min_bars
        )
        if cached is not None:
            return cached

        collected: dict[str, HistoricalBar] = {}
        now_pkt = datetime.now(PKT_TZ)
        year = now_pkt.year
        month = now_pkt.month

        # Fetch month-by-month from /historical (up to 6 months) until we have enough bars
        for _ in range(6):
            try:
                resp = await self._polite_get_or_post(
                    "POST",
                    "/historical",
                    data={"month": month, "year": year, "symbol": symbol},
                )
                month_bars = self.parse_historical_html(resp.text)
                for bar in month_bars:
                    collected[bar.trade_date] = bar
            except Exception as exc:
                logger.warning("Failed /historical for %s (%04d-%02d): %s", symbol, year, month, exc)

            if len(collected) >= max(min_bars, 70):
                break

            month -= 1
            if month == 0:
                month = 12
                year -= 1

        # Fallback to EOD JSON timeseries if HTML /historical returned fewer than min_bars
        if len(collected) < min_bars:
            try:
                resp = await self._polite_get_or_post("GET", f"/timeseries/eod/{symbol}")
                payload = resp.json()
                for entry in payload.get("data", []):
                    if len(entry) >= 4:
                        ts = float(entry[0])
                        dt_str = datetime.fromtimestamp(ts, tz=PKT_TZ).strftime("%Y-%m-%d")
                        close_p = float(entry[1])
                        vol = int(entry[2])
                        open_p = float(entry[3]) if entry[3] else close_p
                        collected.setdefault(
                            dt_str,
                            HistoricalBar(
                                trade_date=dt_str,
                                open_price=open_p,
                                high_price=max(open_p, close_p),
                                low_price=min(open_p, close_p),
                                close_price=close_p,
                                volume=vol,
                            ),
                        )
            except Exception as exc:
                logger.warning("Fallback /timeseries/eod/%s failed: %s", symbol, exc)

        bars = sorted(collected.values(), key=lambda b: b.trade_date)
        if bars:
            await self.cache.save_daily_history(symbol, bars)
        return bars

    @staticmethod
    def parse_historical_html(html: str) -> list[HistoricalBar]:
        soup = BeautifulSoup(html, "html.parser")
        table = soup.find("table")
        if table is None:
            return []

        bars: list[HistoricalBar] = []
        tbody = table.find("tbody") or table
        for tr in tbody.find_all("tr"):
            cells = tr.find_all("td")
            if len(cells) < 6:
                continue
            trade_date = _parse_trade_date(cells[0].get_text(" ", strip=True))
            if not trade_date:
                continue

            open_p = _clean_number(cells[1].get_text(" ", strip=True))
            high_p = _clean_number(cells[2].get_text(" ", strip=True))
            low_p = _clean_number(cells[3].get_text(" ", strip=True))
            close_p = _clean_number(cells[4].get_text(" ", strip=True))
            volume = _clean_int(cells[5].get_text(" ", strip=True))

            if None in (open_p, high_p, low_p, close_p) or close_p <= 0:
                continue

            bars.append(
                HistoricalBar(
                    trade_date=trade_date,
                    open_price=float(open_p),
                    high_price=float(high_p),
                    low_price=float(low_p),
                    close_price=float(close_p),
                    volume=volume,
                )
            )
        return bars
