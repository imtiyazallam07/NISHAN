from datetime import datetime, timezone
from pathlib import Path
from fastapi.testclient import TestClient

from app.cipher import decrypt24, encrypt24, reconstruct_epoch_from_plain24
from app.config import Settings
from app.main import create_app


def make_code(teacher_id: int, epoch: int, secret_key: str) -> str:
    dt = datetime.fromtimestamp(epoch, tz=timezone.utc)
    jan1 = int(datetime(dt.year, 1, 1, tzinfo=timezone.utc).timestamp())
    plain24 = (epoch - jan1) >> 1
    c24 = encrypt24(plain24, secret_key)
    return f"{teacher_id:02X}{c24:06X}"


def build_test_app(tmp_path: Path, now_box: list[int]):
    db_file = tmp_path / "test_nishan.db"
    cfg = Settings(
        database_url=f"sqlite:///{db_file}",
        secret_key="TEST-ONLY-32-BYTE-SECRET-KEY-001",
        jwt_secret="test-jwt-secret-with-at-least-32-bytes",
        google_web_client_id="test-client-id",
        admin_emails=("admin@college.edu",),
        admin_secret_key="test-admin-secret",
        barcode_ttl_sec=20,
        max_clock_skew_future_sec=3,
        allow_dev_teacher=True,
        cache_ttl_sec=30,
        jwt_expire_hours=24,
    )

    def fake_google_verifier(id_token: str, _settings: Settings):
        # Format in tests: "tok:<email>|<sub_id>|<name>"
        _, raw = id_token.split(":", 1)
        email, sub, name = raw.split("|", 2)
        return {"email": email, "sub": sub, "name": name, "email_verified": True, "picture": "https://example.com/p.png"}

    return create_app(settings=cfg, google_verifier=fake_google_verifier, now_epoch_fn=lambda: now_box[0]), cfg


def test_esp32_live_cipher_vectors():
    # Regression test using synthetic test key + verified roundtrip
    secret = "TEST-ONLY-32-BYTE-SECRET-KEY-001"
    epoch = 1797178501
    dt = datetime.fromtimestamp(epoch, tz=timezone.utc)
    jan1 = int(datetime(dt.year, 1, 1, tzinfo=timezone.utc).timestamp())
    plain24 = (epoch - jan1) >> 1
    c24 = encrypt24(plain24, secret)
    assert decrypt24(c24, secret) == plain24
    rec = reconstruct_epoch_from_plain24(plain24, epoch)
    assert rec is not None and abs(epoch - rec) <= 2


def test_full_admin_teacher_student_flow(tmp_path: Path):
    now_box = [1797177971]
    app, cfg = build_test_app(tmp_path, now_box)
    with TestClient(app) as client:
        _run_full_flow_assertions(client, cfg, now_box)


def _run_full_flow_assertions(client: TestClient, cfg: Settings, now_box: list[int]):
    admin_hdr = {"X-Admin-Secret": "test-admin-secret"}

    # 1. Health & Admin Auth guard
    assert client.get("/health").status_code == 200
    assert client.get("/admin").status_code == 200
    assert client.get("/api/v1/admin/sections").status_code == 401

    # 2. Admin creates Sections, Subjects, Teachers, and Assignments
    sec_a = client.post("/api/v1/admin/sections", json={"code": "CSE-A", "department": "CSE"}, headers=admin_hdr)
    assert sec_a.status_code == 201
    assert "semester" not in sec_a.json()
    sec_a_id = sec_a.json()["id"]

    sec_b = client.post("/api/v1/admin/sections", json={"code": "CSE-B", "department": "CSE"}, headers=admin_hdr)
    assert sec_b.status_code == 201
    sec_b_id = sec_b.json()["id"]

    public_sections = {s["code"]: s["department"] for s in client.get("/api/v1/sections").json()}
    assert public_sections.get("24E1P2") == "CSE (IoT)"
    assert public_sections.get("24E1Q1") == "CSE (IoT)"

    sub1 = client.post("/api/v1/admin/subjects", json={"code": "CS-301", "name": "Operating Systems"}, headers=admin_hdr)
    assert sub1.status_code == 201
    sub1_id = sub1.json()["id"]

    tch0 = client.post(
        "/api/v1/admin/teachers",
        json={"id": 0, "email": "dev@college.edu", "name": "Dev Teacher", "is_developer": True},
        headers=admin_hdr,
    )
    assert tch0.status_code == 201

    tch4 = client.post(
        "/api/v1/admin/teachers",
        json={"id": 4, "email": "maya@college.edu", "name": "Prof. Maya"},
        headers=admin_hdr,
    )
    assert tch4.status_code == 201

    asg1 = client.post(
        "/api/v1/admin/assignments",
        json={"section_id": sec_a_id, "subject_id": sub1_id, "teacher_id": 4},
        headers=admin_hdr,
    )
    assert asg1.status_code == 201
    asg1_id = asg1.json()["id"]

    # Unique(section_id, subject_id): same section + subject cannot be assigned twice
    dup_asg = client.post(
        "/api/v1/admin/assignments",
        json={"section_id": sec_a_id, "subject_id": sub1_id, "teacher_id": 0},
        headers=admin_hdr,
    )
    assert dup_asg.status_code == 400

    # 3. Teacher Google Login routes to teacher role
    t_login = client.post("/api/v1/auth/google", json={"id_token": "tok:maya@college.edu|sub_maya|Maya", "device_id": "t-dev-1"})
    assert t_login.status_code == 200
    assert t_login.json()["role"] == "teacher"
    assert t_login.json()["teacher"]["code_hex"] == "04"
    t_hdr = {"Authorization": f"Bearer {t_login.json()['token']}"}

    # Teacher fetches assignments
    asg_resp = client.get("/api/v1/teacher/assignments", headers=t_hdr)
    assert asg_resp.status_code == 200
    assert len(asg_resp.json()["assignments"]) == 1

    # 4. Student First-Time Google Login -> Onboarding
    s1_login = client.post("/api/v1/auth/google", json={"id_token": "tok:aarav@gmail.com|sub_aarav|Aarav", "device_id": "phone-1"})
    assert s1_login.status_code == 200
    assert s1_login.json()["role"] == "student"
    assert s1_login.json()["needs_onboarding"] is True
    onboard_hdr = {"Authorization": f"Bearer {s1_login.json()['token']}"}

    s1_done = client.post(
        "/api/v1/student/onboarding",
        json={
            "name": "Aarav Sharma",
            "registration_number": "REG-001",
            "phone_number": "9876543210",
            "section_id": sec_a_id,
            "class_serial_no": 1,
            "device_id": "phone-1",
        },
        headers=onboard_hdr,
    )
    assert s1_done.status_code == 200
    s1_hdr = {"Authorization": f"Bearer {s1_done.json()['token']}"}

    # Student 2 tries same phone number -> 400 PHONE_ALREADY_REGISTERED
    s2_login = client.post("/api/v1/auth/google", json={"id_token": "tok:rohan@gmail.com|sub_rohan|Rohan", "device_id": "phone-2"})
    s2_onboard_hdr = {"Authorization": f"Bearer {s2_login.json()['token']}"}
    dup_phone = client.post(
        "/api/v1/student/onboarding",
        json={
            "name": "Rohan Das",
            "registration_number": "REG-001",  # allowed non-unique
            "phone_number": "9876543210",      # duplicate unique phone -> must fail!
            "section_id": sec_b_id,
            "class_serial_no": 1,
            "device_id": "phone-2",
        },
        headers=s2_onboard_hdr,
    )
    assert dup_phone.status_code == 400
    assert dup_phone.json()["error"] == "PHONE_ALREADY_REGISTERED"

    # Student 2 with unique phone in Section B succeeds (even with same reg no / serial no)
    s2_done = client.post(
        "/api/v1/student/onboarding",
        json={
            "name": "Rohan Das",
            "registration_number": "REG-001",
            "phone_number": "9876543211",
            "section_id": sec_b_id,
            "class_serial_no": 1,
            "device_id": "phone-2",
        },
        headers=s2_onboard_hdr,
    )
    assert s2_done.status_code == 200
    s2_hdr = {"Authorization": f"Bearer {s2_done.json()['token']}"}

    # 5. Device binding check: Aarav tries signing in on phone-9 -> 400 DEVICE_MISMATCH
    bad_dev = client.post("/api/v1/auth/google", json={"id_token": "tok:aarav@gmail.com|sub_aarav|Aarav", "device_id": "phone-9"})
    assert bad_dev.status_code == 400
    assert bad_dev.json()["error"] == "DEVICE_MISMATCH"

    # 6. Scan before session starts -> 400 NO_ACTIVE_SESSION
    code_now = make_code(4, now_box[0], cfg.secret_key)
    no_sess = client.post("/api/v1/attendance/mark", json={"code": code_now, "device_id": "phone-1"}, headers=s1_hdr)
    assert no_sess.status_code == 400
    assert no_sess.json()["error"] == "NO_ACTIVE_SESSION"

    # 7. Teacher starts session for Section A
    started = client.post("/api/v1/sessions/start", json={"assignment_id": asg1_id, "duration_minutes": 15}, headers=t_hdr)
    assert started.status_code == 201
    sess_id = started.json()["session_id"]

    # 8. Invalid format -> 400, Future -> 400, Expired -> 400, Wrong section -> 400
    bad_fmt = client.post("/api/v1/attendance/mark", json={"code": "NOTHEX", "device_id": "phone-1"}, headers=s1_hdr)
    assert bad_fmt.status_code == 400 and bad_fmt.json()["error"] == "INVALID_BARCODE_FORMAT"

    code_future = make_code(4, now_box[0] + 10, cfg.secret_key)
    fut = client.post("/api/v1/attendance/mark", json={"code": code_future, "device_id": "phone-1"}, headers=s1_hdr)
    assert fut.status_code == 400 and fut.json()["error"] == "BARCODE_FROM_FUTURE"

    code_expired = make_code(4, now_box[0] - 25, cfg.secret_key)
    exp = client.post("/api/v1/attendance/mark", json={"code": code_expired, "device_id": "phone-1"}, headers=s1_hdr)
    assert exp.status_code == 400 and exp.json()["error"] == "BARCODE_EXPIRED"

    # Section B student scans Section A barcode -> 400 WRONG_SECTION
    wrong_sec = client.post("/api/v1/attendance/mark", json={"code": code_now, "device_id": "phone-2"}, headers=s2_hdr)
    assert wrong_sec.status_code == 400 and wrong_sec.json()["error"] == "WRONG_SECTION"

    # Spoofed device_id in request body -> 400 DEVICE_MISMATCH
    spoof = client.post("/api/v1/attendance/mark", json={"code": code_now, "device_id": "phone-other"}, headers=s1_hdr)
    assert spoof.status_code == 400 and spoof.json()["error"] == "DEVICE_MISMATCH"

    # 9. Valid scan by Section A student -> 201 Created in RAM write-behind pool!
    ok_mark = client.post("/api/v1/attendance/mark", json={"code": code_now, "device_id": "phone-1"}, headers=s1_hdr)
    assert ok_mark.status_code == 201
    assert ok_mark.json()["status"] == "marked"
    assert ok_mark.json()["section"] == "CSE-A"
    assert client.get("/health").json()["pending_buffer_count"] == 1

    # Student history & Teacher roster see pending mark immediately before DB flush
    hist = client.get("/api/v1/student/history", headers=s1_hdr)
    assert hist.status_code == 200 and len(hist.json()) == 1

    # Duplicate scan while still in RAM buffer -> 400 ALREADY_MARKED
    dup_mark = client.post("/api/v1/attendance/mark", json={"code": code_now, "device_id": "phone-1"}, headers=s1_hdr)
    assert dup_mark.status_code == 400 and dup_mark.json()["error"] == "ALREADY_MARKED"

    # 10. Teacher roster, bulk CSV student + manual override, flush, CSV export, stop session
    csv_resp = client.post(
        "/api/v1/admin/students/bulk-csv",
        json={"csv": "name,email,registration_number,phone_number,section_code,class_serial_no\nNeha,neha@gmail.com,REG-003,9876543212,CSE-A,2"},
        headers=admin_hdr,
    )
    assert csv_resp.status_code == 201 and csv_resp.json()["inserted"] == 1

    sec_students = client.get(f"/api/v1/teacher/section-students/{sec_a_id}", headers=t_hdr).json()
    neha_id = [s["id"] for s in sec_students if s["name"] == "Neha"][0]

    manual = client.post("/api/v1/attendance/manual", json={"session_id": sess_id, "student_id": neha_id}, headers=t_hdr)
    assert manual.status_code == 201
    assert client.get("/health").json()["pending_buffer_count"] == 2

    roster = client.get(f"/api/v1/attendance/session/{sess_id}", headers=t_hdr)
    assert roster.status_code == 200 and roster.json()["total_present"] == 2

    # Flush buffer to DB and verify duplicate still blocked after flush
    flushed = client.post("/api/v1/admin/flush-buffer", headers=admin_hdr)
    assert flushed.status_code == 200 and flushed.json()["flushed_count"] == 2
    assert client.get("/health").json()["pending_buffer_count"] == 0

    dup_after_flush = client.post("/api/v1/attendance/mark", json={"code": code_now, "device_id": "phone-1"}, headers=s1_hdr)
    assert dup_after_flush.status_code == 400 and dup_after_flush.json()["error"] == "ALREADY_MARKED"

    export = client.get(f"/api/v1/attendance/session/{sess_id}/export", headers=t_hdr)
    assert export.status_code == 200 and "Neha" in export.text and "MANUAL" in export.text

    stopped = client.post("/api/v1/sessions/stop", json={"session_id": sess_id}, headers=t_hdr)
    assert stopped.status_code == 200 and stopped.json()["is_active"] is False

    # Admin resets Aarav's device binding -> Aarav can now log in on phone-9
    students_list = client.get(f"/api/v1/admin/students?section_id={sec_a_id}", headers=admin_hdr).json()
    aarav_id = [s["id"] for s in students_list if s["email"] == "aarav@gmail.com"][0]
    assert client.post(f"/api/v1/admin/students/{aarav_id}/reset-device", headers=admin_hdr).status_code == 200
    rebound = client.post("/api/v1/auth/google", json={"id_token": "tok:aarav@gmail.com|sub_aarav|Aarav", "device_id": "phone-9"})
    assert rebound.status_code == 200 and rebound.json()["student"]["bound_device_id"] == "phone-9"


def test_production_placeholder_key_rejected(monkeypatch):
    import pytest
    from app.config import load_settings, validate_production_secrets

    monkeypatch.setenv("DATABASE_URL", "postgresql+psycopg://u:p@host:6543/postgres")
    monkeypatch.setenv("SECRET_KEY", "REPLACE_WITH_SAME_32_CHAR_SECRET_KEY_AS_ESP32")
    monkeypatch.setenv("JWT_SECRET", "valid-jwt-secret-with-at-least-32-bytes-ok")
    monkeypatch.setenv("ADMIN_SECRET_KEY", "valid-admin-secret-key")
    with pytest.raises(RuntimeError):
        validate_production_secrets(load_settings())
