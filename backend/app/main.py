import asyncio
import csv
import hmac
import io
import logging
import re
import time
from contextlib import asynccontextmanager, suppress
from datetime import datetime, timedelta, timezone
from typing import Any, Callable

from fastapi import Body, Depends, FastAPI, Header, Query
from fastapi.responses import HTMLResponse, JSONResponse, PlainTextResponse
from sqlalchemy import and_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from .admin_ui import ADMIN_HTML
from .auth import create_jwt, decode_jwt, extract_bearer_token, verify_google_token
from .buffer import AttendanceWriteBuffer, BufferedAttendance
from .cache import HotPathCache
from .cipher import decrypt24, reconstruct_epoch_from_plain24
from .config import Settings, load_settings, validate_production_secrets
from .db import Database
from .models import (
    AttendanceRecord,
    AttendanceSession,
    Section,
    Student,
    Subject,
    Teacher,
    TeachingAssignment,
    new_uuid,
)
from .schemas import (
    AdminAssignmentCreate,
    AdminSectionCreate,
    AdminStudentCreate,
    AdminSubjectCreate,
    AdminTeacherCreate,
    GoogleAuthRequest,
    ManualAttendanceRequest,
    MarkAttendanceRequest,
    StartSessionRequest,
    StopSessionRequest,
    StudentOnboardingRequest,
)

HEX8_RE = re.compile(r"^[0-9A-Fa-f]{8}$")
logger = logging.getLogger("nishan")


def rejected(error_code: str, message: str, status_code: int = 400) -> JSONResponse:
    return JSONResponse(
        status_code=status_code,
        content={"status": "rejected", "error": error_code, "message": message},
    )


def create_app(
    settings: Settings | None = None,
    google_verifier: Callable[[str, Settings], dict[str, Any]] | None = None,
    now_epoch_fn: Callable[[], int] | None = None,
) -> FastAPI:
    cfg = settings or load_settings()
    database = Database(cfg.database_url)
    cache = HotPathCache(ttl_sec=cfg.cache_ttl_sec)
    write_buffer = AttendanceWriteBuffer()
    verify_google = google_verifier or verify_google_token
    get_now_epoch = now_epoch_fn or (lambda: int(time.time()))

    def flush_buffer_once() -> int:
        if write_buffer.pending_count() == 0:
            return 0
        with database.SessionLocal() as db_sess:
            return write_buffer.flush(db_sess)

    async def periodic_flush_loop() -> None:
        interval = max(5, cfg.attendance_flush_interval_sec)
        while True:
            await asyncio.sleep(interval)
            try:
                flushed = await asyncio.to_thread(flush_buffer_once)
                if flushed:
                    logger.info("Flushed %d buffered attendance records to database.", flushed)
            except Exception:
                logger.exception("Periodic attendance buffer flush failed; keeping records in pool for retry.")

    def seed_default_sections() -> None:
        defaults = [("24E1P2", "CSE (IoT)"), ("24E1Q1", "CSE (IoT)")]
        with Session(database.engine) as db_sess:
            existing = {
                s.code.upper(): s
                for s in db_sess.scalars(select(Section).where(Section.code.in_([c for c, _ in defaults]))).all()
            }
            changed = False
            for code, dept in defaults:
                sec = existing.get(code)
                if sec is None:
                    db_sess.add(Section(code=code, department=dept))
                    changed = True
                elif not sec.department:
                    sec.department = dept
                    changed = True
            if changed:
                db_sess.commit()

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        validate_production_secrets(cfg)
        database.create_tables()
        seed_default_sections()
        flush_task = asyncio.create_task(periodic_flush_loop())
        try:
            yield
        finally:
            flush_task.cancel()
            with suppress(asyncio.CancelledError):
                await flush_task
            try:
                flush_buffer_once()
            except Exception:
                logger.exception("Shutdown buffer flush failed.")

    app = FastAPI(title="NISHAN Attendance Backend", version="1.0.0", lifespan=lifespan)
    app.state.settings = cfg
    app.state.database = database
    app.state.cache = cache
    app.state.write_buffer = write_buffer

    def get_db():
        yield from database.get_session()

    def require_auth(token: str = Depends(extract_bearer_token)) -> dict[str, Any]:
        return decode_jwt(token, cfg)

    def require_admin(
        x_admin_secret: str | None = Header(default=None),
        authorization: str | None = Header(default=None),
    ) -> str:
        if (
            x_admin_secret
            and cfg.admin_secret_key
            and not cfg.admin_secret_key.upper().startswith("REPLACE_WITH")
            and hmac.compare_digest(x_admin_secret.encode("utf-8"), cfg.admin_secret_key.encode("utf-8"))
        ):
            return "secret-admin"
        if authorization and authorization.lower().startswith("bearer "):
            claims = decode_jwt(authorization.split(" ", 1)[1].strip(), cfg)
            email = str(claims.get("email", "")).lower()
            if email and email in cfg.admin_emails:
                return email
        raise ValueError("ADMIN_UNAUTHORIZED")

    @app.exception_handler(ValueError)
    async def _value_error_handler(_req, exc: ValueError):
        if str(exc) == "ADMIN_UNAUTHORIZED":
            return rejected("ADMIN_UNAUTHORIZED", "Admin authentication required.", status_code=401)
        return rejected("BAD_REQUEST", str(exc), status_code=400)

    @app.get("/health")
    def health() -> dict[str, Any]:
        return {
            "status": "ok",
            "service": "nishan",
            "server_epoch": get_now_epoch(),
            "pending_buffer_count": write_buffer.pending_count(),
        }

    # ------------------------------------------------------------------
    # Google-only Auth & First-Login Student Onboarding
    # ------------------------------------------------------------------
    @app.post("/api/v1/auth/google")
    def auth_google(payload: GoogleAuthRequest, db: Session = Depends(get_db)):
        claims = verify_google(payload.id_token, cfg)
        email = str(claims["email"]).strip().lower()
        sub = str(claims["sub"])
        google_name = str(claims.get("name") or email.split("@")[0])
        picture_url = claims.get("picture")

        # 1. Check if email belongs to a registered teacher in DB
        teacher = cache.get_teacher_by_email(db, email)
        if teacher is not None:
            if not teacher.is_active:
                return rejected("TEACHER_INACTIVE", "Teacher account is disabled.", status_code=403)
            jwt_token = create_jwt(
                {
                    "role": "teacher",
                    "teacher_id": teacher.id,
                    "code_hex": teacher.code_hex,
                    "email": teacher.email,
                    "name": teacher.name,
                },
                cfg,
            )
            return {
                "role": "teacher",
                "needs_onboarding": False,
                "token": jwt_token,
                "teacher": {
                    "id": teacher.id,
                    "code_hex": teacher.code_hex,
                    "name": teacher.name,
                    "email": teacher.email,
                    "picture_url": picture_url,
                },
            }

        # 2. Otherwise route into Student interface
        student = db.scalar(select(Student).where((Student.google_sub == sub) | (Student.email == email)))
        if student is None:
            onboarding_token = create_jwt(
                {
                    "role": "student_onboarding",
                    "email": email,
                    "google_sub": sub,
                    "name": google_name,
                    "picture_url": picture_url,
                },
                cfg,
                expire_hours=2,
            )
            return {
                "role": "student",
                "needs_onboarding": True,
                "token": onboarding_token,
                "prefill": {"name": google_name, "email": email, "picture_url": picture_url},
            }

        # Enforce 1-phone binding for existing students
        if student.bound_device_id and student.bound_device_id != payload.device_id:
            return rejected(
                "DEVICE_MISMATCH",
                "This Google account is already bound to another phone. Ask an admin to reset your device.",
                status_code=400,
            )

        updated = False
        if not student.google_sub:
            student.google_sub = sub
            updated = True
        if not student.bound_device_id:
            student.bound_device_id = payload.device_id
            updated = True
        if picture_url and student.picture_url != picture_url:
            student.picture_url = picture_url
            updated = True
        if updated:
            db.commit()

        section = db.get(Section, student.section_id)
        jwt_token = create_jwt(
            {
                "role": "student",
                "student_id": student.id,
                "registration_number": student.registration_number,
                "class_serial_no": student.class_serial_no,
                "section_id": student.section_id,
                "section_code": section.code if section else "",
                "bound_device_id": student.bound_device_id,
                "email": student.email,
                "name": student.name,
            },
            cfg,
        )
        return {
            "role": "student",
            "needs_onboarding": False,
            "token": jwt_token,
            "student": {
                "id": student.id,
                "name": student.name,
                "email": student.email,
                "registration_number": student.registration_number,
                "phone_number": student.phone_number,
                "section_id": student.section_id,
                "section_code": section.code if section else "",
                "class_serial_no": student.class_serial_no,
                "picture_url": student.picture_url,
                "bound_device_id": student.bound_device_id,
            },
        }

    @app.get("/api/v1/sections")
    def list_public_sections(db: Session = Depends(get_db)):
        rows = db.scalars(select(Section).order_by(Section.code)).all()
        return [{"id": s.id, "code": s.code, "department": s.department} for s in rows]

    @app.post("/api/v1/student/onboarding")
    def complete_student_onboarding(
        payload: StudentOnboardingRequest,
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "student_onboarding":
            return rejected("INVALID_ROLE", "Onboarding token required.")

        email = str(claims["email"]).lower()
        sub = str(claims["google_sub"])
        section = db.get(Section, payload.section_id)
        if not section:
            return rejected("INVALID_SECTION", "Selected section does not exist.")

        # Enforce unique phone_number only among onboarding inputs
        existing_phone = db.scalar(select(Student).where(Student.phone_number == payload.phone_number.strip()))
        if existing_phone:
            return rejected("PHONE_ALREADY_REGISTERED", "This phone number is already registered to another student.")

        student = Student(
            name=payload.name.strip(),
            email=email,
            google_sub=sub,
            registration_number=payload.registration_number.strip(),
            phone_number=payload.phone_number.strip(),
            section_id=section.id,
            class_serial_no=payload.class_serial_no,
            picture_url=claims.get("picture_url"),
            bound_device_id=payload.device_id,
        )
        db.add(student)
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            return rejected("PHONE_ALREADY_REGISTERED", "Email or phone number is already registered.")
        db.refresh(student)

        jwt_token = create_jwt(
            {
                "role": "student",
                "student_id": student.id,
                "registration_number": student.registration_number,
                "class_serial_no": student.class_serial_no,
                "section_id": student.section_id,
                "section_code": section.code,
                "bound_device_id": student.bound_device_id,
                "email": student.email,
                "name": student.name,
            },
            cfg,
        )
        return {
            "role": "student",
            "needs_onboarding": False,
            "token": jwt_token,
            "student": {
                "id": student.id,
                "name": student.name,
                "email": student.email,
                "registration_number": student.registration_number,
                "phone_number": student.phone_number,
                "section_id": student.section_id,
                "section_code": section.code,
                "class_serial_no": student.class_serial_no,
                "picture_url": student.picture_url,
                "bound_device_id": student.bound_device_id,
            },
        }

    # ------------------------------------------------------------------
    # Student Attendance Marking (1 DB query hot path) & History
    # ------------------------------------------------------------------
    @app.post("/api/v1/attendance/mark", status_code=201)
    def mark_attendance(
        payload: MarkAttendanceRequest,
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "student":
            return rejected("INVALID_ROLE", "Student token required.")

        if claims.get("bound_device_id") and claims["bound_device_id"] != payload.device_id:
            return rejected("DEVICE_MISMATCH", "Scan came from an unbound device.")

        raw_code = payload.code.strip().upper()
        if not HEX8_RE.match(raw_code):
            return rejected("INVALID_BARCODE_FORMAT", "Scan the 8-character barcode on the NISHAN display.")

        teacher_id = int(raw_code[:2], 16)
        if teacher_id == 0 and not cfg.allow_dev_teacher:
            return rejected("INVALID_TEACHER_ID", "Developer teacher code is disabled.")

        teacher = cache.get_teacher_by_id(db, teacher_id)
        if not teacher or not teacher.is_active:
            return rejected("INVALID_TEACHER_ID", f"No active teacher for node #{raw_code[:2]}.")

        cipher24 = int(raw_code[2:], 16)
        plain24 = decrypt24(cipher24, cfg.secret_key)
        server_epoch = get_now_epoch()
        barcode_epoch = reconstruct_epoch_from_plain24(plain24, server_epoch)
        if barcode_epoch is None:
            return rejected("INVALID_BARCODE_TIME", "Unrecognized barcode timestamp.")

        delta = server_epoch - barcode_epoch
        if delta > cfg.barcode_ttl_sec:
            return rejected(
                "BARCODE_EXPIRED",
                f"Code expired ({delta}s old, max {cfg.barcode_ttl_sec}s). Wait for the next barcode, then try again.",
            )
        if delta < -cfg.max_clock_skew_future_sec:
            return rejected("BARCODE_FROM_FUTURE", "Invalid barcode timestamp.")

        active = cache.get_active_session(db, teacher_id)
        if active is None:
            return rejected("NO_ACTIVE_SESSION", "Ask your teacher to start an attendance session.")

        now_dt = datetime.fromtimestamp(server_epoch, tz=timezone.utc)
        ends_at = active.ends_at
        if ends_at is not None and ends_at.tzinfo is None:
            ends_at = ends_at.replace(tzinfo=timezone.utc)
        if ends_at is not None and now_dt > ends_at:
            cache.invalidate_sessions()
            return rejected("NO_ACTIVE_SESSION", "Attendance session has ended.")

        if claims.get("section_id") != active.section_id:
            return rejected(
                "WRONG_SECTION",
                f"This session is for section {active.section_code}, not your enrolled section.",
            )

        # Store in RAM write-behind pool (0 DB writes per scan; flushed every 2 minutes)
        attendance_id = new_uuid()
        teacher_label = f"Teacher #{teacher.code_hex}" if not teacher.is_developer else "Teacher #00 (Dev)"
        buffered_item = BufferedAttendance(
            id=attendance_id,
            session_id=active.session_id,
            assignment_id=active.assignment_id,
            teacher_id=teacher_id,
            student_id=claims["student_id"],
            student_name=str(claims.get("name", "")),
            registration_number=str(claims.get("registration_number", "")),
            class_serial_no=int(claims.get("class_serial_no", 0)),
            section_code=active.section_code,
            subject_code=active.subject_code,
            subject_name=active.subject_name,
            teacher_code_hex=teacher.code_hex,
            teacher_name=teacher.name,
            code_hex=raw_code,
            barcode_epoch=barcode_epoch,
            server_epoch=server_epoch,
            device_id=payload.device_id,
            manual_override=False,
            marked_at=now_dt,
        )
        if not write_buffer.try_enqueue(db, buffered_item):
            return rejected("ALREADY_MARKED", "You've already checked in for this session.")

        return JSONResponse(
            status_code=201,
            content={
                "status": "marked",
                "attendance_id": attendance_id,
                "session_id": active.session_id,
                "teacher_id": teacher_id,
                "teacher_label": teacher_label,
                "section": active.section_code,
                "subject": active.subject_code,
                "subject_name": active.subject_name,
                "student_id": claims["student_id"],
                "registration_number": claims.get("registration_number", ""),
                "code": raw_code,
                "barcode_epoch": barcode_epoch,
                "server_epoch": server_epoch,
                "delay_seconds": max(0, delta),
                "marked_at": now_dt.isoformat(),
            },
        )

    @app.get("/api/v1/student/history")
    def student_history(claims: dict[str, Any] = Depends(require_auth), db: Session = Depends(get_db)):
        if claims.get("role") != "student":
            return rejected("INVALID_ROLE", "Student token required.")
        stmt = (
            select(AttendanceRecord, AttendanceSession, Section, Subject, Teacher)
            .join(AttendanceSession, AttendanceRecord.session_id == AttendanceSession.id)
            .join(Section, AttendanceSession.section_id == Section.id)
            .join(Subject, AttendanceSession.subject_id == Subject.id)
            .join(Teacher, AttendanceRecord.teacher_id == Teacher.id)
            .where(AttendanceRecord.student_id == claims["student_id"])
            .order_by(AttendanceRecord.marked_at.desc())
            .limit(50)
        )
        rows = db.execute(stmt).all()
        by_session: dict[str, dict[str, Any]] = {}
        for rec, sess, sec, sub, tch in rows:
            by_session[sess.id] = {
                "attendance_id": rec.id,
                "session_id": sess.id,
                "section": sec.code,
                "subject_code": sub.code,
                "subject_name": sub.name,
                "teacher_code_hex": tch.code_hex,
                "teacher_name": tch.name,
                "manual_override": rec.manual_override,
                "delay_seconds": max(0, rec.server_epoch - rec.barcode_epoch),
                "marked_at": rec.marked_at.isoformat(),
            }
        for item in write_buffer.pending_for_student(claims["student_id"]):
            by_session.setdefault(
                item.session_id,
                {
                    "attendance_id": item.id,
                    "session_id": item.session_id,
                    "section": item.section_code,
                    "subject_code": item.subject_code,
                    "subject_name": item.subject_name,
                    "teacher_code_hex": item.teacher_code_hex,
                    "teacher_name": item.teacher_name,
                    "manual_override": item.manual_override,
                    "delay_seconds": max(0, item.server_epoch - item.barcode_epoch),
                    "marked_at": item.marked_at.isoformat(),
                },
            )
        return sorted(by_session.values(), key=lambda r: r["marked_at"], reverse=True)[:50]

    # ------------------------------------------------------------------
    # Teacher Endpoints
    # ------------------------------------------------------------------
    @app.get("/api/v1/teacher/assignments")
    def teacher_assignments(claims: dict[str, Any] = Depends(require_auth), db: Session = Depends(get_db)):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        teacher_id = int(claims["teacher_id"])
        stmt = (
            select(TeachingAssignment, Section, Subject)
            .join(Section, TeachingAssignment.section_id == Section.id)
            .join(Subject, TeachingAssignment.subject_id == Subject.id)
            .where(TeachingAssignment.teacher_id == teacher_id)
            .order_by(Section.code, Subject.code)
        )
        rows = db.execute(stmt).all()
        assignments = []
        for asg, sec, sub in rows:
            total_students = db.query(Student).filter(Student.section_id == sec.id).count()
            assignments.append(
                {
                    "assignment_id": asg.id,
                    "section_id": sec.id,
                    "section_code": sec.code,
                    "subject_id": sub.id,
                    "subject_code": sub.code,
                    "subject_name": sub.name,
                    "total_students": total_students,
                }
            )
        active = cache.get_active_session(db, teacher_id)
        return {
            "assignments": assignments,
            "active_session": (
                {
                    "session_id": active.session_id,
                    "assignment_id": active.assignment_id,
                    "section_code": active.section_code,
                    "subject_code": active.subject_code,
                    "subject_name": active.subject_name,
                    "starts_at": active.starts_at.isoformat(),
                    "ends_at": active.ends_at.isoformat() if active.ends_at else None,
                }
                if active
                else None
            ),
        }

    @app.post("/api/v1/sessions/start", status_code=201)
    def start_session(
        payload: StartSessionRequest,
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        teacher_id = int(claims["teacher_id"])
        asg = db.get(TeachingAssignment, payload.assignment_id)
        if not asg or asg.teacher_id != teacher_id:
            return rejected("INVALID_ASSIGNMENT", "Teaching assignment not found for this teacher.")

        # Close any previously active session for this teacher
        prev_active = db.scalars(
            select(AttendanceSession).where(
                and_(AttendanceSession.teacher_id == teacher_id, AttendanceSession.is_active.is_(True))
            )
        ).all()
        now_dt = datetime.fromtimestamp(get_now_epoch(), tz=timezone.utc)
        for s in prev_active:
            s.is_active = False
            s.ends_at = now_dt

        ends_at = now_dt + timedelta(minutes=payload.duration_minutes) if payload.duration_minutes else None
        sess = AttendanceSession(
            assignment_id=asg.id,
            teacher_id=teacher_id,
            section_id=asg.section_id,
            subject_id=asg.subject_id,
            starts_at=now_dt,
            ends_at=ends_at,
            is_active=True,
        )
        db.add(sess)
        db.commit()
        db.refresh(sess)
        write_buffer.mark_session_seeded(sess.id)
        cache.invalidate_sessions()

        sec = db.get(Section, asg.section_id)
        sub = db.get(Subject, asg.subject_id)
        return {
            "session_id": sess.id,
            "assignment_id": asg.id,
            "section_code": sec.code if sec else "",
            "subject_code": sub.code if sub else "",
            "subject_name": sub.name if sub else "",
            "starts_at": sess.starts_at.isoformat(),
            "ends_at": sess.ends_at.isoformat() if sess.ends_at else None,
            "is_active": True,
        }

    @app.post("/api/v1/sessions/stop")
    def stop_session(
        payload: StopSessionRequest,
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        sess = db.get(AttendanceSession, payload.session_id)
        if not sess or sess.teacher_id != int(claims["teacher_id"]):
            return rejected("SESSION_NOT_FOUND", "Session not found.")
        sess.is_active = False
        sess.ends_at = datetime.fromtimestamp(get_now_epoch(), tz=timezone.utc)
        db.commit()
        cache.invalidate_sessions()
        write_buffer.flush(db)
        return {"session_id": sess.id, "is_active": False, "ends_at": sess.ends_at.isoformat()}

    @app.get("/api/v1/attendance/session/{session_id}")
    def session_roster(
        session_id: str,
        after: str | None = Query(default=None),
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        sess = db.get(AttendanceSession, session_id)
        if not sess or sess.teacher_id != int(claims["teacher_id"]):
            return rejected("SESSION_NOT_FOUND", "Session not found.")

        after_dt: datetime | None = None
        stmt = (
            select(AttendanceRecord, Student)
            .join(Student, AttendanceRecord.student_id == Student.id)
            .where(AttendanceRecord.session_id == session_id)
            .order_by(AttendanceRecord.marked_at.desc())
        )
        if after:
            try:
                after_dt = datetime.fromisoformat(after.replace("Z", "+00:00"))
                stmt = stmt.where(AttendanceRecord.marked_at > after_dt)
            except ValueError:
                return rejected("INVALID_CURSOR", "Invalid 'after' ISO timestamp.")

        rows = db.execute(stmt).all()
        by_student: dict[str, dict[str, Any]] = {}
        for rec, stu in rows:
            by_student[stu.id] = {
                "attendance_id": rec.id,
                "student_id": stu.id,
                "name": stu.name,
                "registration_number": stu.registration_number,
                "class_serial_no": stu.class_serial_no,
                "code_hex": rec.code_hex,
                "manual_override": rec.manual_override,
                "delay_seconds": max(0, rec.server_epoch - rec.barcode_epoch),
                "marked_at": rec.marked_at.isoformat(),
            }
        pending_items = write_buffer.pending_for_session(session_id)
        for item in pending_items:
            if after_dt is not None and item.marked_at <= after_dt:
                continue
            by_student.setdefault(
                item.student_id,
                {
                    "attendance_id": item.id,
                    "student_id": item.student_id,
                    "name": item.student_name,
                    "registration_number": item.registration_number,
                    "class_serial_no": item.class_serial_no,
                    "code_hex": item.code_hex,
                    "manual_override": item.manual_override,
                    "delay_seconds": max(0, item.server_epoch - item.barcode_epoch),
                    "marked_at": item.marked_at.isoformat(),
                },
            )

        db_present_ids = set(db.scalars(select(AttendanceRecord.student_id).where(AttendanceRecord.session_id == session_id)).all())
        for item in pending_items:
            db_present_ids.add(item.student_id)
        total_enrolled = db.query(Student).filter(Student.section_id == sess.section_id).count()
        records_out = sorted(by_student.values(), key=lambda r: r["marked_at"], reverse=True)
        return {
            "session_id": session_id,
            "is_active": sess.is_active,
            "total_enrolled": total_enrolled,
            "total_present": len(db_present_ids),
            "records": records_out,
        }

    @app.get("/api/v1/teacher/section-students/{section_id}")
    def teacher_section_students(
        section_id: str,
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        rows = db.scalars(
            select(Student).where(Student.section_id == section_id).order_by(Student.class_serial_no)
        ).all()
        return [
            {
                "id": s.id,
                "name": s.name,
                "registration_number": s.registration_number,
                "class_serial_no": s.class_serial_no,
            }
            for s in rows
        ]

    @app.post("/api/v1/attendance/manual", status_code=201)
    def manual_attendance(
        payload: ManualAttendanceRequest,
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        teacher_id = int(claims["teacher_id"])
        sess = db.get(AttendanceSession, payload.session_id)
        if not sess or sess.teacher_id != teacher_id:
            return rejected("SESSION_NOT_FOUND", "Session not found.")
        student = db.get(Student, payload.student_id)
        if not student or student.section_id != sess.section_id:
            return rejected("WRONG_SECTION", "Student does not belong to this session's section.")

        now_epoch = get_now_epoch()
        now_dt = datetime.fromtimestamp(now_epoch, tz=timezone.utc)
        sec = db.get(Section, sess.section_id)
        sub = db.get(Subject, sess.subject_id)
        tch = cache.get_teacher_by_id(db, teacher_id)
        attendance_id = new_uuid()
        buffered_item = BufferedAttendance(
            id=attendance_id,
            session_id=sess.id,
            assignment_id=sess.assignment_id,
            teacher_id=teacher_id,
            student_id=student.id,
            student_name=student.name,
            registration_number=student.registration_number,
            class_serial_no=student.class_serial_no,
            section_code=sec.code if sec else "",
            subject_code=sub.code if sub else "",
            subject_name=sub.name if sub else "",
            teacher_code_hex=tch.code_hex if tch else f"{teacher_id:02X}",
            teacher_name=tch.name if tch else "",
            code_hex="MANUAL",
            barcode_epoch=now_epoch,
            server_epoch=now_epoch,
            device_id="teacher-manual",
            manual_override=True,
            marked_at=now_dt,
        )
        if not write_buffer.try_enqueue(db, buffered_item):
            return rejected("ALREADY_MARKED", "Student is already marked for this session.")
        return {"status": "marked", "attendance_id": attendance_id, "manual_override": True, "marked_at": now_dt.isoformat()}

    @app.get("/api/v1/teacher/sessions")
    def teacher_sessions(claims: dict[str, Any] = Depends(require_auth), db: Session = Depends(get_db)):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        teacher_id = int(claims["teacher_id"])
        stmt = (
            select(AttendanceSession, Section, Subject)
            .join(Section, AttendanceSession.section_id == Section.id)
            .join(Subject, AttendanceSession.subject_id == Subject.id)
            .where(AttendanceSession.teacher_id == teacher_id)
            .order_by(AttendanceSession.starts_at.desc())
            .limit(40)
        )
        rows = db.execute(stmt).all()
        out = []
        for sess, sec, sub in rows:
            present_ids = set(db.scalars(select(AttendanceRecord.student_id).where(AttendanceRecord.session_id == sess.id)).all())
            for item in write_buffer.pending_for_session(sess.id):
                present_ids.add(item.student_id)
            enrolled = db.query(Student).filter(Student.section_id == sec.id).count()
            out.append(
                {
                    "session_id": sess.id,
                    "section_code": sec.code,
                    "subject_code": sub.code,
                    "subject_name": sub.name,
                    "is_active": sess.is_active,
                    "present_count": len(present_ids),
                    "total_enrolled": enrolled,
                    "starts_at": sess.starts_at.isoformat(),
                    "ends_at": sess.ends_at.isoformat() if sess.ends_at else None,
                }
            )
        return out

    @app.get("/api/v1/attendance/session/{session_id}/export")
    def export_session_csv(
        session_id: str,
        claims: dict[str, Any] = Depends(require_auth),
        db: Session = Depends(get_db),
    ):
        if claims.get("role") != "teacher":
            return rejected("INVALID_ROLE", "Teacher token required.")
        sess = db.get(AttendanceSession, session_id)
        if not sess or sess.teacher_id != int(claims["teacher_id"]):
            return rejected("SESSION_NOT_FOUND", "Session not found.")
        write_buffer.flush(db)
        sec = db.get(Section, sess.section_id)
        sub = db.get(Subject, sess.subject_id)
        stmt = (
            select(AttendanceRecord, Student)
            .join(Student, AttendanceRecord.student_id == Student.id)
            .where(AttendanceRecord.session_id == session_id)
            .order_by(Student.class_serial_no)
        )
        rows = db.execute(stmt).all()
        buf = io.StringIO()
        writer = csv.writer(buf)
        writer.writerow(["Section", "Subject", "ClassSerial", "RegistrationNumber", "Name", "Email", "Mode", "MarkedAtUTC"])
        for rec, stu in rows:
            writer.writerow(
                [
                    sec.code if sec else "",
                    sub.code if sub else "",
                    stu.class_serial_no,
                    stu.registration_number,
                    stu.name,
                    stu.email,
                    "MANUAL" if rec.manual_override else "SCAN",
                    rec.marked_at.isoformat(),
                ]
            )
        return PlainTextResponse(
            content=buf.getvalue(),
            media_type="text/csv",
            headers={"Content-Disposition": f'attachment; filename="nishan_{session_id[:8]}.csv"'},
        )

    # ------------------------------------------------------------------
    # Admin Web Page & Admin CRUD Endpoints
    # ------------------------------------------------------------------
    @app.get("/admin", response_class=HTMLResponse)
    def admin_page():
        return HTMLResponse(content=ADMIN_HTML)

    @app.get("/api/v1/admin/sections")
    def admin_list_sections(_admin: str = Depends(require_admin), db: Session = Depends(get_db)):
        rows = db.scalars(select(Section).order_by(Section.code)).all()
        return [{"id": s.id, "code": s.code, "department": s.department} for s in rows]

    @app.post("/api/v1/admin/sections", status_code=201)
    def admin_create_section(
        payload: AdminSectionCreate,
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        sec = Section(code=payload.code.strip().upper(), department=payload.department.strip())
        db.add(sec)
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            return rejected("DUPLICATE_SECTION", "Section code already exists.")
        return {"id": sec.id, "code": sec.code, "department": sec.department}

    @app.get("/api/v1/admin/subjects")
    def admin_list_subjects(_admin: str = Depends(require_admin), db: Session = Depends(get_db)):
        rows = db.scalars(select(Subject).order_by(Subject.code)).all()
        return [{"id": s.id, "code": s.code, "name": s.name} for s in rows]

    @app.post("/api/v1/admin/subjects", status_code=201)
    def admin_create_subject(
        payload: AdminSubjectCreate,
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        sub = Subject(code=payload.code.strip().upper(), name=payload.name.strip())
        db.add(sub)
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            return rejected("DUPLICATE_SUBJECT", "Subject code already exists.")
        return {"id": sub.id, "code": sub.code, "name": sub.name}

    @app.get("/api/v1/admin/teachers")
    def admin_list_teachers(_admin: str = Depends(require_admin), db: Session = Depends(get_db)):
        rows = db.scalars(select(Teacher).order_by(Teacher.id)).all()
        return [
            {
                "id": t.id,
                "code_hex": t.code_hex,
                "email": t.email,
                "name": t.name,
                "is_developer": t.is_developer,
                "is_active": t.is_active,
            }
            for t in rows
        ]

    @app.post("/api/v1/admin/teachers", status_code=201)
    def admin_create_teacher(
        payload: AdminTeacherCreate,
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        t = Teacher(
            id=payload.id,
            code_hex=f"{payload.id:02X}",
            email=payload.email.strip().lower(),
            name=payload.name.strip(),
            is_developer=payload.is_developer or (payload.id == 0),
            is_active=payload.is_active,
        )
        db.add(t)
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            return rejected("DUPLICATE_TEACHER", "Teacher ID or email already exists.")
        cache.invalidate_teachers()
        return {"id": t.id, "code_hex": t.code_hex, "email": t.email, "name": t.name}

    @app.get("/api/v1/admin/assignments")
    def admin_list_assignments(_admin: str = Depends(require_admin), db: Session = Depends(get_db)):
        stmt = (
            select(TeachingAssignment, Section, Subject, Teacher)
            .join(Section, TeachingAssignment.section_id == Section.id)
            .join(Subject, TeachingAssignment.subject_id == Subject.id)
            .join(Teacher, TeachingAssignment.teacher_id == Teacher.id)
            .order_by(Section.code, Subject.code)
        )
        rows = db.execute(stmt).all()
        return [
            {
                "id": a.id,
                "section_id": sec.id,
                "section_code": sec.code,
                "subject_id": sub.id,
                "subject_code": sub.code,
                "subject_name": sub.name,
                "teacher_id": t.id,
                "teacher_code_hex": t.code_hex,
                "teacher_name": t.name,
            }
            for a, sec, sub, t in rows
        ]

    @app.post("/api/v1/admin/assignments", status_code=201)
    def admin_create_assignment(
        payload: AdminAssignmentCreate,
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        asg = TeachingAssignment(
            section_id=payload.section_id,
            subject_id=payload.subject_id,
            teacher_id=payload.teacher_id,
        )
        db.add(asg)
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            return rejected("ASSIGNMENT_CONFLICT", "Subject already assigned for this section or invalid IDs.")
        return {"id": asg.id}

    @app.get("/api/v1/admin/students")
    def admin_list_students(
        section_id: str | None = Query(default=None),
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        stmt = select(Student, Section).join(Section, Student.section_id == Section.id).order_by(Section.code, Student.class_serial_no)
        if section_id:
            stmt = stmt.where(Student.section_id == section_id)
        rows = db.execute(stmt).all()
        return [
            {
                "id": s.id,
                "name": s.name,
                "email": s.email,
                "registration_number": s.registration_number,
                "phone_number": s.phone_number,
                "section_id": s.section_id,
                "section_code": sec.code,
                "class_serial_no": s.class_serial_no,
                "bound_device_id": s.bound_device_id,
            }
            for s, sec in rows
        ]

    @app.post("/api/v1/admin/students", status_code=201)
    def admin_create_student(
        payload: AdminStudentCreate,
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        if not db.get(Section, payload.section_id):
            return rejected("INVALID_SECTION", "Section not found.")
        stu = Student(
            name=payload.name.strip(),
            email=payload.email.strip().lower(),
            registration_number=payload.registration_number.strip(),
            phone_number=payload.phone_number.strip(),
            section_id=payload.section_id,
            class_serial_no=payload.class_serial_no,
        )
        db.add(stu)
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            return rejected("DUPLICATE_STUDENT", "Student email or phone number already exists.")
        return {"id": stu.id, "email": stu.email, "phone_number": stu.phone_number}

    @app.post("/api/v1/admin/students/bulk-csv", status_code=201)
    def admin_bulk_csv_students(
        body: dict[str, str] = Body(...),
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        raw_csv = body.get("csv", "").strip()
        if not raw_csv:
            return rejected("EMPTY_CSV", "No CSV rows provided.")
        sections_by_code = {s.code.upper(): s.id for s in db.scalars(select(Section)).all()}
        reader = csv.reader(io.StringIO(raw_csv))
        inserted = 0
        for row in reader:
            if not row or len(row) < 6:
                continue
            if row[0].strip().lower() == "name":
                continue
            name, email, reg_no, phone, sec_code, serial = [c.strip() for c in row[:6]]
            sec_id = sections_by_code.get(sec_code.upper())
            if not sec_id:
                db.rollback()
                return rejected("INVALID_SECTION", f"Unknown section code: {sec_code}")
            db.add(
                Student(
                    name=name,
                    email=email.lower(),
                    registration_number=reg_no,
                    phone_number=phone,
                    section_id=sec_id,
                    class_serial_no=int(serial),
                )
            )
            inserted += 1
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            return rejected("DUPLICATE_STUDENT", "Duplicate email or phone number in CSV.")
        return {"inserted": inserted}

    @app.post("/api/v1/admin/students/{student_id}/reset-device")
    def admin_reset_device(
        student_id: str,
        _admin: str = Depends(require_admin),
        db: Session = Depends(get_db),
    ):
        stu = db.get(Student, student_id)
        if not stu:
            return rejected("STUDENT_NOT_FOUND", "Student not found.", status_code=404)
        stu.bound_device_id = None
        db.commit()
        return {"status": "reset", "student_id": stu.id}

    @app.post("/api/v1/admin/flush-buffer")
    def admin_flush_buffer(_admin: str = Depends(require_admin), db: Session = Depends(get_db)):
        flushed = write_buffer.flush(db)
        return {"status": "flushed", "flushed_count": flushed, "pending_remaining": write_buffer.pending_count()}

    return app


app = create_app()
