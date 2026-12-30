import hashlib
import json

from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health_endpoint():
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "UP", "service": "smart-import"}


def test_analysis_requires_configured_service_token(monkeypatch):
    monkeypatch.delenv("SMART_IMPORT_SERVICE_TOKEN", raising=False)
    response = client.post(
        "/api/v1/imports/analyze",
        files={"file": ("statement.pdf", b"pdf", "application/pdf")},
    )
    assert response.status_code == 503


def test_analysis_rejects_missing_or_invalid_service_token(monkeypatch):
    monkeypatch.setenv("SMART_IMPORT_SERVICE_TOKEN", "core-to-smart-import-secret")
    response = client.post(
        "/api/v1/imports/analyze",
        headers={"X-Smart-Import-Token": "wrong-token"},
        files={"file": ("statement.pdf", b"pdf", "application/pdf")},
    )
    assert response.status_code == 401


def test_rejects_unsupported_document_type_after_authentication(monkeypatch):
    monkeypatch.setenv("SMART_IMPORT_SERVICE_TOKEN", "core-to-smart-import-secret")
    response = client.post(
        "/api/v1/imports/analyze",
        headers={"X-Smart-Import-Token": "core-to-smart-import-secret"},
        files={"file": ("statement.txt", b"not a supported statement", "text/plain")},
    )
    assert response.status_code == 415


def test_rejects_empty_supported_document_after_authentication(monkeypatch):
    monkeypatch.setenv("SMART_IMPORT_SERVICE_TOKEN", "core-to-smart-import-secret")
    response = client.post(
        "/api/v1/imports/analyze",
        headers={"X-Smart-Import-Token": "core-to-smart-import-secret"},
        files={"file": ("statement.pdf", b"", "application/pdf")},
    )
    assert response.status_code == 400



def test_analysis_returns_server_generated_provenance(monkeypatch):
    monkeypatch.setenv("SMART_IMPORT_SERVICE_TOKEN", "core-to-smart-import-secret")
    monkeypatch.setenv("GEMINI_API_KEY", "synthetic-test-key")

    class FakeModels:
        def generate_content(self, **kwargs):
            return type(
                "FakeResponse",
                (),
                {"text": json.dumps({"document_type": "PORTFOLIO_REPORT", "positions": []})},
            )()

    class FakeClient:
        models = FakeModels()

    monkeypatch.setattr("app.main.genai.Client", lambda **kwargs: FakeClient())
    payload = b"synthetic-anonymized-document"
    response = client.post(
        "/api/v1/imports/analyze",
        headers={"X-Smart-Import-Token": "core-to-smart-import-secret"},
        files={"file": ("statement.pdf", payload, "application/pdf")},
    )

    assert response.status_code == 200
    body = response.json()
    assert body["document_type"] == "PORTFOLIO_REPORT"
    assert body["extraction_id"]
    assert body["source_file_sha256"] == hashlib.sha256(payload).hexdigest()
    assert body["model"]
    assert body["extracted_at"]


def test_rejects_upload_over_configured_size(monkeypatch):
    monkeypatch.setenv("SMART_IMPORT_SERVICE_TOKEN", "core-to-smart-import-secret")
    monkeypatch.setattr("app.main.MAX_FILE_BYTES", 4)
    response = client.post(
        "/api/v1/imports/analyze",
        headers={"X-Smart-Import-Token": "core-to-smart-import-secret"},
        files={"file": ("statement.pdf", b"12345", "application/pdf")},
    )
    assert response.status_code == 413
