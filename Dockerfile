FROM python:3.11-slim AS api
RUN apt-get update && apt-get install -y --no-install-recommends git libsndfile1 && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY pyproject.toml /app/
COPY retraining /app/retraining
RUN pip install --no-cache-dir .
ENV PYTHONUNBUFFERED=1

FROM api AS worker
# CPU host: avoid downloading several GB of unnecessary CUDA dependencies.
RUN pip install --no-cache-dir torch --index-url https://download.pytorch.org/whl/cpu && pip install --no-cache-dir '.[training]'
