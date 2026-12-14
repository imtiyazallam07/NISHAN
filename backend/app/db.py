from typing import Generator
from sqlalchemy import create_engine, inspect, text
from sqlalchemy.orm import Session, sessionmaker

from .models import Base


def build_engine(database_url: str):
    if database_url.startswith("sqlite"):
        return create_engine(
            database_url,
            connect_args={"check_same_thread": False},
            future=True,
        )
    # Optimized for Supabase Transaction Pooler (port 6543, PgBouncer) on weak Render instances
    connect_args = {}
    if "psycopg" in database_url:
        connect_args["prepare_threshold"] = None
    return create_engine(
        database_url,
        pool_size=3,
        max_overflow=2,
        pool_pre_ping=True,
        connect_args=connect_args,
        future=True,
    )


class Database:
    def __init__(self, database_url: str):
        self.database_url = database_url
        self._engine = None
        self._session_local = None

    @property
    def engine(self):
        if self._engine is None:
            self._engine = build_engine(self.database_url)
            self._session_local = sessionmaker(bind=self._engine, autoflush=False, autocommit=False, future=True)
        return self._engine

    def create_tables(self) -> None:
        Base.metadata.create_all(bind=self.engine)
        cols = {c["name"] for c in inspect(self.engine).get_columns("sections")}
        if "semester" in cols:
            with self.engine.begin() as conn:
                conn.execute(text("ALTER TABLE sections DROP COLUMN semester"))

    def get_session(self) -> Generator[Session, None, None]:
        _ = self.engine
        db = self._session_local()
        try:
            yield db
        finally:
            db.close()
