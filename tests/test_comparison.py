"""
BITTU AI - Comparison System Tests
Tests for answer comparison, merging and debate engine.
"""

import pytest

from brain.answer_comparator import AnswerComparator
from brain.answer_merger import AnswerMerger
from brain.debate_engine import DebateEngine


@pytest.fixture
def comparator():
    return AnswerComparator()


@pytest.fixture
def merger():
    return AnswerMerger()


@pytest.fixture
def debate_engine():
    return DebateEngine()


def test_comparator_initialization(comparator):
    assert comparator is not None


def test_merger_initialization(merger):
    assert merger is not None


def test_debate_engine_initialization(debate_engine):
    assert debate_engine is not None


def test_comparator_has_public_methods(comparator):
    methods = [
        name for name in dir(comparator)
        if not name.startswith("_")
        and callable(getattr(comparator, name))
    ]

    assert methods


def test_merger_has_public_methods(merger):
    methods = [
        name for name in dir(merger)
        if not name.startswith("_")
        and callable(getattr(merger, name))
    ]

    assert methods


def test_debate_engine_has_public_methods(debate_engine):
    methods = [
        name for name in dir(debate_engine)
        if not name.startswith("_")
        and callable(getattr(debate_engine, name))
    ]

    assert methods


def test_comparison_modules_are_independent():
    comparator = AnswerComparator()
    merger = AnswerMerger()
    debate = DebateEngine()

    assert comparator is not merger
    assert merger is not debate
    assert comparator is not debate
