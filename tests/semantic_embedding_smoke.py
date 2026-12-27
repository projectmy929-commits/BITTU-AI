"""Network-enabled smoke test for the local multilingual E5 model.

This test downloads the MIT-licensed ONNX model via FastEmbed; it never calls
an external embedding API or any paid inference provider.
"""
import math

from backend.embeddings import EmbeddingService


def cosine(left, right):
    return sum(a * b for a, b in zip(left, right))


def main():
    service = EmbeddingService()
    if not service.available:
        raise SystemExit("Local embeddings unexpectedly disabled.")

    hindi_query = "मुझे अपना पासवर्ड बदलना है"
    english_passage = "I need to change my password"
    unrelated_hindi_passage = "आज आसमान साफ है और धूप निकली है"

    query_vector = service.embed_one(hindi_query, task_type="RETRIEVAL_QUERY")
    passage_vectors = service.embed_many(
        [english_passage, unrelated_hindi_passage],
        task_type="RETRIEVAL_DOCUMENT",
    )
    vectors = [query_vector, *passage_vectors]
    if query_vector is None or len(passage_vectors) != 2:
        raise SystemExit("Expected one query vector and two passage vectors.")
    if any(vector is None or len(vector) != 1536 for vector in vectors):
        raise SystemExit("Expected 1536-dimensional vectors for existing pgvector columns.")
    if any(not math.isfinite(value) for vector in vectors for value in vector):
        raise SystemExit("Embedding output contains non-finite values.")

    cross_lingual_score = cosine(query_vector, passage_vectors[0])
    unrelated_score = cosine(query_vector, passage_vectors[1])
    if cross_lingual_score <= unrelated_score:
        raise SystemExit(
            "Hindi query did not rank its English equivalent above an unrelated Hindi passage."
        )

    print({
        "status": "passed",
        "backend": "local_fastembed",
        "model": service.model_name,
        "vector_dimensions": len(query_vector),
        "cross_lingual_similarity": round(cross_lingual_score, 4),
        "unrelated_similarity": round(unrelated_score, 4),
        "paid_embedding_api_calls": 0,
    })


if __name__ == "__main__":
    main()
