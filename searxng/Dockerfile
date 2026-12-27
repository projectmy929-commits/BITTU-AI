FROM searxng/searxng:latest

# Load the separately maintained BITTU access guard as an external Python
# module. SearXNG's plugin registry imports the fully qualified module path
# from settings.yml; relying on the core package directory is brittle across
# upstream container revisions.
ENV PYTHONPATH=/usr/local/searxng

COPY settings.yml /etc/searxng/settings.yml
COPY bittu_api_guard.py /usr/local/searxng/bittu_api_guard.py
COPY limiter.toml /etc/searxng/limiter.toml

EXPOSE 10000
