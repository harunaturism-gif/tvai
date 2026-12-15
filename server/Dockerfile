FROM python:3.12-slim
WORKDIR /app
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 AITV_DB=/app/data/catalog.sqlite3
COPY requirements.txt .
RUN --mount=type=secret,id=pip_ca \
    if [ -f /run/secrets/pip_ca ]; then export PIP_CERT=/run/secrets/pip_ca; fi; \
    pip install --no-cache-dir --disable-pip-version-check -r requirements.txt \
    && mkdir -p /app/data && chown 10001:10001 /app/data
COPY --chmod=0444 catalog.py device.py service.py links.tsv test_server.py smoke.py ./
USER 10001:10001
RUN python -m unittest -q
EXPOSE 8000
CMD ["python", "-m", "uvicorn", "service:create_app", "--factory", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--no-access-log", "--no-proxy-headers", "--limit-concurrency", "64", "--ws", "none"]
