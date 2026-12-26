FROM searxng/searxng:2026.12.25-06c57d66c

COPY settings.yml /etc/searxng/settings.yml
COPY limiter.toml /etc/searxng/limiter.toml
COPY bittu_auth_plugin.py /etc/searxng/bittu_auth_plugin.py

ENV PYTHONPATH="/etc/searxng:${PYTHONPATH}"

EXPOSE 10000
