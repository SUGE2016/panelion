ARG PYTHON_RUNTIME_IMAGE
FROM ${PYTHON_RUNTIME_IMAGE}
WORKDIR /app
COPY requirements.lock.txt ./
RUN pip install --no-cache-dir -r requirements.lock.txt
COPY src ./src
COPY ui/dist ./ui
ENV PYTHONPATH=/app/src IDP_UI_DIR=/app/ui
USER 10001:10001
EXPOSE 8080
CMD ["uvicorn","di_identity.main:app","--host","0.0.0.0","--port","8080","--no-access-log"]
