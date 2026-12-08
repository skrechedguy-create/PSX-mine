from __future__ import annotations

from datetime import datetime, time, timedelta
from zoneinfo import ZoneInfo

from app.models import MarketStatus

PKT_TZ = ZoneInfo("Asia/Karachi")

# Mon (0) - Thu (3): 09:30 - 15:30 (360 minutes)
MON_THU_OPEN = time(9, 30)
MON_THU_CLOSE = time(15, 30)
MON_THU_TOTAL_MINUTES = 360

# Fri (4): 09:15 - 12:00 (165 min) & 14:30 - 16:30 (120 min) => 285 minutes total
FRI_MORNING_OPEN = time(9, 15)
FRI_MORNING_CLOSE = time(12, 0)
FRI_AFTERNOON_OPEN = time(14, 30)
FRI_AFTERNOON_CLOSE = time(16, 30)
FRI_MORNING_MINUTES = 165
FRI_AFTERNOON_MINUTES = 120
FRI_TOTAL_MINUTES = FRI_MORNING_MINUTES + FRI_AFTERNOON_MINUTES


def _minutes_between(start: time, end: time) -> int:
    start_min = start.hour * 60 + start.minute
    end_min = end.hour * 60 + end.minute
    return max(0, end_min - start_min)


def _next_session_open(now_pkt: datetime) -> datetime:
    """Compute the next PSX session open timestamp in Asia/Karachi."""
    wd = now_pkt.weekday()
    t = now_pkt.time()

    if wd in (0, 1, 2, 3) and t < MON_THU_OPEN:
        return datetime.combine(now_pkt.date(), MON_THU_OPEN, tzinfo=PKT_TZ)
    if wd == 4:
        if t < FRI_MORNING_OPEN:
            return datetime.combine(now_pkt.date(), FRI_MORNING_OPEN, tzinfo=PKT_TZ)
        if FRI_MORNING_CLOSE <= t < FRI_AFTERNOON_OPEN:
            return datetime.combine(now_pkt.date(), FRI_AFTERNOON_OPEN, tzinfo=PKT_TZ)

    # Advance day-by-day until Mon-Fri
    candidate_date = now_pkt.date() + timedelta(days=1)
    while candidate_date.weekday() >= 5:
        candidate_date += timedelta(days=1)
    open_time = FRI_MORNING_OPEN if candidate_date.weekday() == 4 else MON_THU_OPEN
    return datetime.combine(candidate_date, open_time, tzinfo=PKT_TZ)


def get_market_status(now: datetime | None = None) -> MarketStatus:
    """
    Evaluate PSX trading hours in Asia/Karachi:
      - Mon-Thu: 09:30 - 15:30 PKT
      - Fri:     09:15 - 12:00 PKT & 14:30 - 16:30 PKT
      - Sat-Sun: Closed
    """
    now_pkt = now.astimezone(PKT_TZ) if now is not None else datetime.now(PKT_TZ)
    wd = now_pkt.weekday()
    t = now_pkt.time()

    if wd in (0, 1, 2, 3):
        if MON_THU_OPEN <= t < MON_THU_CLOSE:
            elapsed = _minutes_between(MON_THU_OPEN, t)
            fraction = max(0.05, min(1.0, elapsed / MON_THU_TOTAL_MINUTES))
            return MarketStatus(
                is_open=True,
                session_name="REGULAR",
                current_pkt_time=now_pkt.isoformat(),
                elapsed_minutes=elapsed,
                total_session_minutes=MON_THU_TOTAL_MINUTES,
                time_fraction=round(fraction, 4),
                next_open_pkt=now_pkt.isoformat(),
                note="PSX Regular Session active (Mon-Thu 09:30-15:30 PKT).",
            )
        next_open = _next_session_open(now_pkt)
        elapsed = MON_THU_TOTAL_MINUTES if t >= MON_THU_CLOSE else 0
        return MarketStatus(
            is_open=False,
            session_name="PRE_OPEN" if t < MON_THU_OPEN else "CLOSED",
            current_pkt_time=now_pkt.isoformat(),
            elapsed_minutes=elapsed,
            total_session_minutes=MON_THU_TOTAL_MINUTES,
            time_fraction=1.0,
            next_open_pkt=next_open.isoformat(),
            note="PSX market is currently closed; serving latest session snapshot.",
        )

    if wd == 4:
        if FRI_MORNING_OPEN <= t < FRI_MORNING_CLOSE:
            elapsed = _minutes_between(FRI_MORNING_OPEN, t)
            fraction = max(0.05, min(1.0, elapsed / FRI_TOTAL_MINUTES))
            return MarketStatus(
                is_open=True,
                session_name="FRIDAY_MORNING",
                current_pkt_time=now_pkt.isoformat(),
                elapsed_minutes=elapsed,
                total_session_minutes=FRI_TOTAL_MINUTES,
                time_fraction=round(fraction, 4),
                next_open_pkt=now_pkt.isoformat(),
                note="PSX Friday Morning Session active (09:15-12:00 PKT).",
            )
        if FRI_MORNING_CLOSE <= t < FRI_AFTERNOON_OPEN:
            next_open = _next_session_open(now_pkt)
            fraction = max(0.05, min(1.0, FRI_MORNING_MINUTES / FRI_TOTAL_MINUTES))
            return MarketStatus(
                is_open=False,
                session_name="FRIDAY_BREAK",
                current_pkt_time=now_pkt.isoformat(),
                elapsed_minutes=FRI_MORNING_MINUTES,
                total_session_minutes=FRI_TOTAL_MINUTES,
                time_fraction=round(fraction, 4),
                next_open_pkt=next_open.isoformat(),
                note="PSX Friday Jummah break (12:00-14:30 PKT).",
            )
        if FRI_AFTERNOON_OPEN <= t < FRI_AFTERNOON_CLOSE:
            elapsed = FRI_MORNING_MINUTES + _minutes_between(FRI_AFTERNOON_OPEN, t)
            fraction = max(0.05, min(1.0, elapsed / FRI_TOTAL_MINUTES))
            return MarketStatus(
                is_open=True,
                session_name="FRIDAY_AFTERNOON",
                current_pkt_time=now_pkt.isoformat(),
                elapsed_minutes=elapsed,
                total_session_minutes=FRI_TOTAL_MINUTES,
                time_fraction=round(fraction, 4),
                next_open_pkt=now_pkt.isoformat(),
                note="PSX Friday Afternoon Session active (14:30-16:30 PKT).",
            )
        next_open = _next_session_open(now_pkt)
        elapsed = FRI_TOTAL_MINUTES if t >= FRI_AFTERNOON_CLOSE else 0
        return MarketStatus(
            is_open=False,
            session_name="PRE_OPEN" if t < FRI_MORNING_OPEN else "CLOSED",
            current_pkt_time=now_pkt.isoformat(),
            elapsed_minutes=elapsed,
            total_session_minutes=FRI_TOTAL_MINUTES,
            time_fraction=1.0,
            next_open_pkt=next_open.isoformat(),
            note="PSX market is currently closed; serving latest session snapshot.",
        )

    # Weekend (Sat/Sun)
    next_open = _next_session_open(now_pkt)
    return MarketStatus(
        is_open=False,
        session_name="WEEKEND_CLOSED",
        current_pkt_time=now_pkt.isoformat(),
        elapsed_minutes=0,
        total_session_minutes=MON_THU_TOTAL_MINUTES,
        time_fraction=1.0,
        next_open_pkt=next_open.isoformat(),
        note="PSX is closed for the weekend; serving latest session snapshot.",
    )
