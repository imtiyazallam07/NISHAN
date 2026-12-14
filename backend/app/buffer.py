from dataclasses import dataclass
from datetime import datetime
from threading import RLock
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.orm import Session

from .models import AttendanceRecord, new_uuid


@dataclass(frozen=True)
class BufferedAttendance:
    id: str
    session_id: str
    assignment_id: str
    teacher_id: int
    student_id: str
    student_name: str
    registration_number: str
    class_serial_no: int
    section_code: str
    subject_code: str
    subject_name: str
    teacher_code_hex: str
    teacher_name: str
    code_hex: str
    barcode_epoch: int
    server_epoch: int
    device_id: str
    manual_override: bool
    marked_at: datetime


class AttendanceWriteBuffer:
    """Thread-safe in-memory write-behind pool flushed to DB in bulk every 2 minutes."""

    def __init__(self) -> None:
        self._lock = RLock()
        self._pending: list[BufferedAttendance] = []
        self._seeded_sessions: set[str] = set()
        self._marked_pairs: set[tuple[str, str]] = set()  # (session_id, student_id)

    def mark_session_seeded(self, session_id: str) -> None:
        with self._lock:
            self._seeded_sessions.add(session_id)

    def ensure_session_seeded(self, db: Session, session_id: str) -> None:
        with self._lock:
            if session_id in self._seeded_sessions:
                return
        existing_student_ids = db.scalars(
            select(AttendanceRecord.student_id).where(AttendanceRecord.session_id == session_id)
        ).all()
        with self._lock:
            if session_id not in self._seeded_sessions:
                for sid in existing_student_ids:
                    self._marked_pairs.add((session_id, sid))
                self._seeded_sessions.add(session_id)

    def try_enqueue(self, db: Session, item: BufferedAttendance) -> bool:
        """Seeds session once if needed, then atomically enqueues if not already marked."""
        self.ensure_session_seeded(db, item.session_id)
        key = (item.session_id, item.student_id)
        with self._lock:
            if key in self._marked_pairs:
                return False
            self._marked_pairs.add(key)
            self._pending.append(item)
            return True

    def pending_for_session(self, session_id: str) -> list[BufferedAttendance]:
        with self._lock:
            return [r for r in self._pending if r.session_id == session_id]

    def pending_for_student(self, student_id: str) -> list[BufferedAttendance]:
        with self._lock:
            return [r for r in self._pending if r.student_id == student_id]

    def pending_count(self) -> int:
        with self._lock:
            return len(self._pending)

    def flush(self, db: Session) -> int:
        """Bulk-inserts all pending attendance records in one DB transaction."""
        with self._lock:
            if not self._pending:
                return 0
            batch = list(self._pending)

        rows = [
            {
                "id": item.id or new_uuid(),
                "session_id": item.session_id,
                "assignment_id": item.assignment_id,
                "teacher_id": item.teacher_id,
                "student_id": item.student_id,
                "code_hex": item.code_hex,
                "barcode_epoch": item.barcode_epoch,
                "server_epoch": item.server_epoch,
                "device_id": item.device_id,
                "manual_override": item.manual_override,
                "marked_at": item.marked_at,
            }
            for item in batch
        ]

        dialect = db.bind.dialect.name if db.bind is not None else "sqlite"
        insert_fn = pg_insert if dialect == "postgresql" else sqlite_insert
        stmt = insert_fn(AttendanceRecord).values(rows).on_conflict_do_nothing(
            index_elements=["session_id", "student_id"]
        )
        db.execute(stmt)
        db.commit()

        flushed_ids = {item.id for item in batch}
        with self._lock:
            self._pending = [item for item in self._pending if item.id not in flushed_ids]
        return len(batch)
