import time
from dataclasses import dataclass
from datetime import datetime
from threading import RLock
from sqlalchemy import select
from sqlalchemy.orm import Session

from .models import AttendanceSession, Section, Subject, Teacher


@dataclass(frozen=True)
class CachedTeacher:
    id: int
    code_hex: str
    email: str
    name: str
    is_developer: bool
    is_active: bool


@dataclass(frozen=True)
class CachedActiveSession:
    session_id: str
    assignment_id: str
    teacher_id: int
    teacher_name: str
    section_id: str
    section_code: str
    subject_id: str
    subject_code: str
    subject_name: str
    starts_at: datetime
    ends_at: datetime | None


class HotPathCache:
    """In-memory TTL cache keeping scan hot path down to 1 DB write."""

    def __init__(self, ttl_sec: int = 30):
        self.ttl_sec = ttl_sec
        self._lock = RLock()
        self._teachers_loaded_at = 0.0
        self._teachers_by_id: dict[int, CachedTeacher] = {}
        self._teachers_by_email: dict[str, CachedTeacher] = {}
        self._sessions_loaded_at = 0.0
        self._active_by_teacher: dict[int, CachedActiveSession] = {}

    def invalidate_teachers(self) -> None:
        with self._lock:
            self._teachers_loaded_at = 0.0

    def invalidate_sessions(self) -> None:
        with self._lock:
            self._sessions_loaded_at = 0.0

    def _ensure_teachers(self, db: Session) -> None:
        now = time.monotonic()
        if (now - self._teachers_loaded_at) < self.ttl_sec:
            return
        rows = db.scalars(select(Teacher)).all()
        by_id: dict[int, CachedTeacher] = {}
        by_email: dict[str, CachedTeacher] = {}
        for t in rows:
            ct = CachedTeacher(
                id=t.id,
                code_hex=t.code_hex.upper(),
                email=t.email.lower(),
                name=t.name,
                is_developer=t.is_developer,
                is_active=t.is_active,
            )
            by_id[ct.id] = ct
            by_email[ct.email] = ct
        self._teachers_by_id = by_id
        self._teachers_by_email = by_email
        self._teachers_loaded_at = now

    def _ensure_sessions(self, db: Session) -> None:
        now = time.monotonic()
        if (now - self._sessions_loaded_at) < self.ttl_sec:
            return
        stmt = (
            select(AttendanceSession, Teacher, Section, Subject)
            .join(Teacher, AttendanceSession.teacher_id == Teacher.id)
            .join(Section, AttendanceSession.section_id == Section.id)
            .join(Subject, AttendanceSession.subject_id == Subject.id)
            .where(AttendanceSession.is_active.is_(True))
        )
        rows = db.execute(stmt).all()
        by_teacher: dict[int, CachedActiveSession] = {}
        for sess, teacher, section, subject in rows:
            by_teacher[sess.teacher_id] = CachedActiveSession(
                session_id=sess.id,
                assignment_id=sess.assignment_id,
                teacher_id=sess.teacher_id,
                teacher_name=teacher.name,
                section_id=sess.section_id,
                section_code=section.code,
                subject_id=sess.subject_id,
                subject_code=subject.code,
                subject_name=subject.name,
                starts_at=sess.starts_at,
                ends_at=sess.ends_at,
            )
        self._active_by_teacher = by_teacher
        self._sessions_loaded_at = now

    def get_teacher_by_id(self, db: Session, teacher_id: int) -> CachedTeacher | None:
        with self._lock:
            self._ensure_teachers(db)
            return self._teachers_by_id.get(teacher_id)

    def get_teacher_by_email(self, db: Session, email: str) -> CachedTeacher | None:
        with self._lock:
            self._ensure_teachers(db)
            return self._teachers_by_email.get(email.strip().lower())

    def get_active_session(self, db: Session, teacher_id: int) -> CachedActiveSession | None:
        with self._lock:
            self._ensure_sessions(db)
            return self._active_by_teacher.get(teacher_id)
