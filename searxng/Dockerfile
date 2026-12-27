FROM searxng/searxng:latest

COPY settings.yml /etc/searxng/settings.yml
COPY bittu_api_guard.py /usr/local/searxng/searxng-src/searx/plugins/bittu_api_guard.py
COPY limiter.toml /etc/searxng/limiter.toml

EXPOSE 10000
