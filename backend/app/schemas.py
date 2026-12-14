from pydantic import BaseModel, Field


class GoogleAuthRequest(BaseModel):
    id_token: str = Field(..., min_length=10)
    device_id: str = Field(..., min_length=2, max_length=128)


class StudentOnboardingRequest(BaseModel):
    name: str = Field(..., min_length=1, max_length=128)
    registration_number: str = Field(..., min_length=1, max_length=64)
    phone_number: str = Field(..., min_length=6, max_length=32)
    section_id: str = Field(..., min_length=1, max_length=36)
    class_serial_no: int = Field(..., ge=1, le=9999)
    device_id: str = Field(..., min_length=2, max_length=128)


class MarkAttendanceRequest(BaseModel):
    code: str = Field(..., min_length=1, max_length=32)
    device_id: str = Field(..., min_length=2, max_length=128)


class StartSessionRequest(BaseModel):
    assignment_id: str = Field(..., min_length=1, max_length=36)
    duration_minutes: int | None = Field(default=None, ge=1, le=240)


class StopSessionRequest(BaseModel):
    session_id: str = Field(..., min_length=1, max_length=36)


class ManualAttendanceRequest(BaseModel):
    session_id: str = Field(..., min_length=1, max_length=36)
    student_id: str = Field(..., min_length=1, max_length=36)


class AdminSectionCreate(BaseModel):
    code: str = Field(..., min_length=1, max_length=32)
    department: str = Field(default="", max_length=64)
    semester: int = Field(default=1, ge=1, le=12)


class AdminSubjectCreate(BaseModel):
    code: str = Field(..., min_length=1, max_length=32)
    name: str = Field(..., min_length=1, max_length=128)


class AdminTeacherCreate(BaseModel):
    id: int = Field(..., ge=0, le=255)
    email: str = Field(..., min_length=3, max_length=255)
    name: str = Field(..., min_length=1, max_length=128)
    is_developer: bool = False
    is_active: bool = True


class AdminAssignmentCreate(BaseModel):
    section_id: str = Field(..., min_length=1, max_length=36)
    subject_id: str = Field(..., min_length=1, max_length=36)
    teacher_id: int = Field(..., ge=0, le=255)


class AdminStudentCreate(BaseModel):
    name: str = Field(..., min_length=1, max_length=128)
    email: str = Field(..., min_length=3, max_length=255)
    registration_number: str = Field(..., min_length=1, max_length=64)
    phone_number: str = Field(..., min_length=6, max_length=32)
    section_id: str = Field(..., min_length=1, max_length=36)
    class_serial_no: int = Field(..., ge=1, le=9999)
