FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY relay.py push.py .
RUN useradd -u 10001 -m relay
USER relay
EXPOSE 7860
CMD ["python", "relay.py"]
