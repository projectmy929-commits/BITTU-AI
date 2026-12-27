"""Network-enabled smoke test for the local multilingual model.

Run in the dedicated GitHub Actions workflow. This test downloads only the
Apache-2.0 ONNX model via FastEmbed; it never calls an embedding API.
"""
import math

from backend.embeddings import EmbeddingService


def cosine(left, right):
    return sum(a * b for a, b in zip(left, right))


def main():
    service = EmbeddingService()
    if not service.available:
        raise SystemExit("Local embeddings unexpectedly disabled.")

    hindi = "मुझे अपना पासवर्ड बदलना है"
    english_translation = "I need to change my password"
    unrelated = "आज आसमान साफ है और धूप निकली है"

    vectors = service.embed_many([hindi, english_translation, unrelated])
    if vectors is None or len(vectors) != 3:
        raise SystemExit("Expected three semantic vectors.")
    if any(len(vector) != 1536 for vector in vectors):
        raise SystemExit("Expected 1536-dimensional vectors for existing pgvector columns.")
    if any(not math.isfinite(value) for vector in vectors for value in vector):
        raise SystemExit("Embedding output contains non-finite values.")

    cross_lingual_score = cosine(vectors[0], vectors[1])
    unrelated_score = cosine(vectors[0], vectors[2])
    if cross_lingual_score <= unrelated_score:
        raise SystemExit(
            "Hindi/English equivalent phrases were not ranked above an unrelated Hindi sentence."
        )

    print({
        "status": "passed",
        "backend": "local_fastembed",
        "model": service.model_name,
        "vector_dimensions": len(vectors[0]),
        "cross_lingual_similarity": round(cross_lingual_score, 4),
        "unrelated_similarity": round(unrelated_score, 4),
        "paid_embedding_api_calls": 0,
    })


if __name__ == "__main__":
    main()
