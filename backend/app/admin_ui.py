ADMIN_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>NISHAN Admin Console</title>
  <style>
    :root {
      --bg: #F8F9FE; --card: #FFFFFF; --hero: #1A174B; --primary: #4038C7;
      --tint: #EAE8FC; --text: #111827; --muted: #64748B;
      --green-bg: #D1FAE5; --green: #047857; --red-bg: #FEE2E2; --red: #DC2626;
      --border: #E2E8F0;
    }
    * { box-sizing: border-box; font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif; }
    body { margin: 0; background: var(--bg); color: var(--text); }
    header { background: var(--hero); color: #fff; padding: 18px 28px; display: flex; justify-content: space-between; align-items: center; }
    header h1 { margin: 0; font-size: 20px; letter-spacing: 0.4px; }
    header span { font-size: 13px; color: #C7D2FE; }
    .container { max-width: 1120px; margin: 24px auto; padding: 0 16px; display: grid; gap: 20px; }
    .card { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 20px; box-shadow: 0 1px 3px rgba(15,23,42,0.04); }
    .card h2 { margin: 0 0 14px; font-size: 16px; color: var(--hero); }
    .grid-2 { display: grid; grid-template-columns: repeat(auto-fit, minmax(320px, 1fr)); gap: 20px; }
    .row { display: flex; gap: 10px; flex-wrap: wrap; margin-bottom: 10px; }
    input, select, textarea { padding: 9px 11px; border: 1px solid var(--border); border-radius: 9px; font-size: 14px; flex: 1; min-width: 130px; }
    button { background: var(--primary); color: #fff; border: none; border-radius: 9px; padding: 9px 16px; font-weight: 600; cursor: pointer; font-size: 14px; }
    button.secondary { background: var(--tint); color: var(--primary); }
    button.danger { background: var(--red-bg); color: var(--red); padding: 5px 10px; font-size: 12px; }
    table { width: 100%; border-collapse: collapse; margin-top: 10px; font-size: 13px; }
    th, td { text-align: left; padding: 8px 10px; border-bottom: 1px solid var(--border); }
    th { color: var(--muted); font-weight: 600; font-size: 12px; text-transform: uppercase; }
    .pill { display: inline-block; padding: 3px 9px; border-radius: 999px; font-size: 12px; font-weight: 600; background: var(--tint); color: var(--primary); }
    .toast { position: fixed; bottom: 20px; right: 20px; padding: 12px 16px; border-radius: 10px; font-weight: 600; display: none; z-index: 99; }
    .toast.ok { background: var(--green-bg); color: var(--green); display: block; }
    .toast.err { background: var(--red-bg); color: var(--red); display: block; }
  </style>
</head>
<body>
  <header>
    <div>
      <h1>NISHAN Admin Console</h1>
      <span>Sections · Subjects · Faculty Assignments · Students (Supabase)</span>
    </div>
    <div style="display:flex; gap:8px; align-items:center;">
      <input id="adminSecret" type="password" placeholder="Admin Secret Key" style="min-width:200px; background:#2D296B; color:#fff; border-color:#4338CA;" />
      <button onclick="saveAuthAndLoad()">Connect</button>
    </div>
  </header>

  <div class="container">
    <div class="grid-2">
      <div class="card">
        <h2>1. Sections</h2>
        <div class="row">
          <input id="secCode" placeholder="Code (e.g. CSE-A)" />
          <input id="secDept" placeholder="Department (e.g. CSE)" />
          <input id="secSem" type="number" value="5" min="1" max="12" style="max-width:85px;" />
          <button onclick="createSection()">Add Section</button>
        </div>
        <div id="sectionsList"></div>
      </div>

      <div class="card">
        <h2>2. Subjects</h2>
        <div class="row">
          <input id="subCode" placeholder="Code (e.g. CS-301)" />
          <input id="subName" placeholder="Subject Name" />
          <button onclick="createSubject()">Add Subject</button>
        </div>
        <div id="subjectsList"></div>
      </div>
    </div>

    <div class="grid-2">
      <div class="card">
        <h2>3. Faculty (Teachers 00–FF)</h2>
        <div class="row">
          <input id="tchId" type="number" min="0" max="255" placeholder="ID (0-255)" style="max-width:110px;" />
          <input id="tchName" placeholder="Full Name" />
          <input id="tchEmail" placeholder="Google Email" />
          <button onclick="createTeacher()">Add Teacher</button>
        </div>
        <table><thead><tr><th>Hex</th><th>Name</th><th>Email</th><th>Type</th></tr></thead><tbody id="teachersBody"></tbody></table>
      </div>

      <div class="card">
        <h2>4. Assign Faculty → Section &amp; Subject</h2>
        <div class="row">
          <select id="asgSection"></select>
          <select id="asgSubject"></select>
          <select id="asgTeacher"></select>
          <button onclick="createAssignment()">Assign</button>
        </div>
        <table><thead><tr><th>Section</th><th>Subject</th><th>Faculty</th></tr></thead><tbody id="assignmentsBody"></tbody></table>
      </div>
    </div>

    <div class="card">
      <h2>5. Add Student (Single or Bulk CSV)</h2>
      <div class="row">
        <input id="stuName" placeholder="Full Name" />
        <input id="stuEmail" placeholder="Google Email ID" />
        <input id="stuReg" placeholder="Registration No." />
        <input id="stuPhone" placeholder="Phone Number (Unique)" />
        <select id="stuSection"></select>
        <input id="stuSerial" type="number" min="1" placeholder="Serial No." style="max-width:110px;" />
        <button onclick="createStudent()">Add Student</button>
      </div>
      <div class="row" style="margin-top:12px;">
        <textarea id="csvInput" rows="3" placeholder="Bulk CSV: name,email,registration_number,phone_number,section_code,class_serial_no"></textarea>
        <button class="secondary" onclick="bulkImportStudents()">Import CSV</button>
      </div>
      <div class="row" style="margin-top:14px; align-items:center;">
        <strong style="font-size:13px; color:var(--muted);">Filter by Section:</strong>
        <select id="filterSection" onchange="loadAll()" style="max-width:200px;"><option value="">All Sections</option></select>
      </div>
      <table>
        <thead><tr><th>Serial</th><th>Name</th><th>Reg No.</th><th>Email</th><th>Phone</th><th>Section</th><th>Device</th></tr></thead>
        <tbody id="studentsBody"></tbody>
      </table>
    </div>
  </div>

  <div id="toast" class="toast"></div>

  <script>
    const keyStorage = "nishan_admin_secret";
    document.getElementById("adminSecret").value = localStorage.getItem(keyStorage) || "";

    function toast(msg, isErr = false) {
      const el = document.getElementById("toast");
      el.textContent = msg;
      el.className = "toast " + (isErr ? "err" : "ok");
      setTimeout(() => { el.className = "toast"; }, 3200);
    }

    async function api(path, opts = {}) {
      const secret = document.getElementById("adminSecret").value.trim();
      const headers = { "Content-Type": "application/json", ...(opts.headers || {}) };
      if (secret) headers["X-Admin-Secret"] = secret;
      const res = await fetch(path, { ...opts, headers });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.message || data.detail?.message || JSON.stringify(data));
      return data;
    }

    function saveAuthAndLoad() {
      localStorage.setItem(keyStorage, document.getElementById("adminSecret").value.trim());
      loadAll();
    }

    async function loadAll() {
      try {
        const [sections, subjects, teachers, assignments, students] = await Promise.all([
          api("/api/v1/admin/sections"),
          api("/api/v1/admin/subjects"),
          api("/api/v1/admin/teachers"),
          api("/api/v1/admin/assignments"),
          api("/api/v1/admin/students" + (document.getElementById("filterSection").value ? "?section_id=" + document.getElementById("filterSection").value : ""))
        ]);

        document.getElementById("sectionsList").innerHTML = sections.map(s => `<span class="pill" style="margin:3px;">${s.code} (${s.department || "Gen"} · Sem ${s.semester})</span>`).join("");
        document.getElementById("subjectsList").innerHTML = subjects.map(s => `<span class="pill" style="margin:3px;">${s.code} · ${s.name}</span>`).join("");

        const secOpts = sections.map(s => `<option value="${s.id}">${s.code}</option>`).join("");
        document.getElementById("asgSection").innerHTML = secOpts;
        document.getElementById("stuSection").innerHTML = secOpts;
        const curFilter = document.getElementById("filterSection").value;
        document.getElementById("filterSection").innerHTML = `<option value="">All Sections</option>` + secOpts;
        document.getElementById("filterSection").value = curFilter;

        document.getElementById("asgSubject").innerHTML = subjects.map(s => `<option value="${s.id}">${s.code} - ${s.name}</option>`).join("");
        document.getElementById("asgTeacher").innerHTML = teachers.map(t => `<option value="${t.id}">#${t.code_hex} · ${t.name}</option>`).join("");

        document.getElementById("teachersBody").innerHTML = teachers.map(t =>
          `<tr><td><span class="pill">${t.code_hex}</span></td><td>${t.name}</td><td>${t.email}</td><td>${t.is_developer ? "Dev" : "Faculty"}</td></tr>`
        ).join("");

        document.getElementById("assignmentsBody").innerHTML = assignments.map(a =>
          `<tr><td>${a.section_code}</td><td>${a.subject_code} (${a.subject_name})</td><td>#${a.teacher_code_hex} ${a.teacher_name}</td></tr>`
        ).join("");

        document.getElementById("studentsBody").innerHTML = students.map(s =>
          `<tr><td>${s.class_serial_no}</td><td>${s.name}</td><td>${s.registration_number}</td><td>${s.email}</td><td>${s.phone_number}</td><td><span class="pill">${s.section_code}</span></td><td>${s.bound_device_id ? `<button class="danger" onclick="resetDevice('${s.id}')">Reset (${s.bound_device_id.slice(0,8)})</button>` : "Unbound"}</td></tr>`
        ).join("");
      } catch (e) {
        toast(e.message, true);
      }
    }

    async function createSection() {
      try {
        await api("/api/v1/admin/sections", { method: "POST", body: JSON.stringify({ code: secCode.value, department: secDept.value, semester: Number(secSem.value) }) });
        secCode.value = ""; toast("Section added"); loadAll();
      } catch (e) { toast(e.message, true); }
    }
    async function createSubject() {
      try {
        await api("/api/v1/admin/subjects", { method: "POST", body: JSON.stringify({ code: subCode.value, name: subName.value }) });
        subCode.value = ""; subName.value = ""; toast("Subject added"); loadAll();
      } catch (e) { toast(e.message, true); }
    }
    async function createTeacher() {
      try {
        const id = Number(tchId.value);
        await api("/api/v1/admin/teachers", { method: "POST", body: JSON.stringify({ id, name: tchName.value, email: tchEmail.value, is_developer: id === 0, is_active: true }) });
        tchName.value = ""; tchEmail.value = ""; toast("Teacher saved"); loadAll();
      } catch (e) { toast(e.message, true); }
    }
    async function createAssignment() {
      try {
        await api("/api/v1/admin/assignments", { method: "POST", body: JSON.stringify({ section_id: asgSection.value, subject_id: asgSubject.value, teacher_id: Number(asgTeacher.value) }) });
        toast("Faculty assigned"); loadAll();
      } catch (e) { toast(e.message, true); }
    }
    async function createStudent() {
      try {
        await api("/api/v1/admin/students", { method: "POST", body: JSON.stringify({ name: stuName.value, email: stuEmail.value, registration_number: stuReg.value, phone_number: stuPhone.value, section_id: stuSection.value, class_serial_no: Number(stuSerial.value) }) });
        stuName.value = ""; stuEmail.value = ""; stuReg.value = ""; stuPhone.value = ""; stuSerial.value = "";
        toast("Student added"); loadAll();
      } catch (e) { toast(e.message, true); }
    }
    async function bulkImportStudents() {
      try {
        const res = await api("/api/v1/admin/students/bulk-csv", { method: "POST", body: JSON.stringify({ csv: csvInput.value }) });
        csvInput.value = ""; toast(`Imported ${res.inserted} students`); loadAll();
      } catch (e) { toast(e.message, true); }
    }
    async function resetDevice(id) {
      try {
        await api(`/api/v1/admin/students/${id}/reset-device`, { method: "POST" });
        toast("Device binding reset"); loadAll();
      } catch (e) { toast(e.message, true); }
    }

    if (document.getElementById("adminSecret").value) loadAll();
  </script>
</body>
</html>
"""
