import { useCallback, useEffect, useMemo, useState } from "react";
import {
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  Copy,
  FileQuestion,
  LoaderCircle,
  Play,
  Search,
  Sparkles,
} from "lucide-react";
import { Link, useNavigate } from "@tanstack/react-router";
import { PageLayout, PageTitle, SectionCard } from "@/components/layout/PageLayout";
import { Button } from "@/components/ui/button";
import { startAttempt } from "@/lib/attempt-api";
import { extractApiError } from "@/lib/api-client";
import { duplicateQuiz, fetchSubjectQuizzes } from "@/lib/quiz-api";
import { fetchSubjects } from "@/lib/subject-api";
import type { QuizPage, QuizSummary } from "@/types/quiz";
import type { Subject } from "@/types/subject";

const PAGE_SIZE = 10;
const difficultyLabels: Record<string, string> = {
  EASY: "Dễ",
  MEDIUM: "Trung bình",
  HARD: "Khó",
};

export function QuizLibraryPage() {
  const navigate = useNavigate();
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [subjectId, setSubjectId] = useState("");
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const [result, setResult] = useState<QuizPage | null>(null);
  const [allQuizzes, setAllQuizzes] = useState<QuizSummary[]>([]);
  const [loadingSubjects, setLoadingSubjects] = useState(true);
  const [loading, setLoading] = useState(false);
  const [startingId, setStartingId] = useState<string | null>(null);
  const [duplicatingId, setDuplicatingId] = useState<string | null>(null);
  const [shuffleQuestions, setShuffleQuestions] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    fetchSubjects()
      .then((items) => {
        if (active) setSubjects(items);
      })
      .catch((cause: unknown) => {
        if (active) setError(extractApiError(cause).message);
      })
      .finally(() => {
        if (active) setLoadingSubjects(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const load = useCallback(async () => {
    if (loadingSubjects) return;
    if (subjects.length === 0) {
      setResult(null);
      setAllQuizzes([]);
      return;
    }
    setLoading(true);
    setError("");
    try {
      if (subjectId) {
        setResult(await fetchSubjectQuizzes(subjectId, page, PAGE_SIZE));
        setAllQuizzes([]);
      } else {
        const pages = await Promise.all(
          subjects.map((subject) => fetchSubjectQuizzes(subject.id, 0, 100)),
        );
        const merged = pages
          .flatMap((item) => item.content)
          .toSorted(
            (left, right) =>
              new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime(),
          );
        setAllQuizzes(merged);
        setResult(null);
      }
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, [loadingSubjects, subjects, subjectId, page]);

  useEffect(() => {
    void load();
  }, [load]);

  function changeSubject(value: string) {
    setPage(0);
    setSubjectId(value);
  }

  const displayedQuizzes = useMemo(() => {
    const base = subjectId ? (result?.content ?? []) : allQuizzes;
    const keyword = search.trim().toLowerCase();
    if (!keyword) return base;
    return base.filter(
      (quiz) =>
        quiz.title.toLowerCase().includes(keyword) ||
        quiz.subjectName.toLowerCase().includes(keyword),
    );
  }, [subjectId, result, allQuizzes, search]);

  async function beginQuiz(id: string) {
    setStartingId(id);
    setError("");
    try {
      const attempt = await startAttempt(id, shuffleQuestions);
      await navigate({ to: "/exam/$attemptId", params: { attemptId: attempt.attempt_id } });
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setStartingId(null);
    }
  }

  async function duplicateCurrentQuiz(id: string) {
    setDuplicatingId(id);
    setError("");
    try {
      const duplicate = await duplicateQuiz(id);
      await navigate({ to: "/quizzes/$id", params: { id: duplicate.id } });
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setDuplicatingId(null);
    }
  }

  const totalCount = subjectId ? (result?.totalElements ?? 0) : displayedQuizzes.length;

  return (
    <PageLayout
      title="Bộ đề"
      description="Duyệt bộ đề theo môn học, làm bài luyện tập, sao chép hoặc xuất PDF."
      action={
        <Button asChild>
          <Link to="/quiz-generator">
            <Sparkles /> Tạo đề bằng AI
          </Link>
        </Button>
      }
    >
      <SectionCard>
        <PageTitle
          detail={
            <div className="flex flex-wrap items-center gap-2">
              <label className="flex items-center gap-2 rounded-lg border border-input bg-card px-3 py-1.5 text-sm">
                <Search className="size-4 text-muted-foreground" />
                <input
                  aria-label="Tìm bộ đề"
                  value={search}
                  onChange={(event) => setSearch(event.target.value)}
                  placeholder="Tìm tên bộ đề…"
                  className="w-36 bg-transparent text-sm text-ink outline-none sm:w-44"
                />
              </label>
              <label className="flex items-center gap-2 text-sm text-muted-foreground">
                Môn học
                <select
                  aria-label="Lọc theo môn học"
                  className="rounded-lg border border-input bg-card px-3 py-2 text-sm text-ink"
                  value={subjectId}
                  onChange={(event) => changeSubject(event.target.value)}
                  disabled={loadingSubjects || subjects.length === 0}
                >
                  <option value="">Tất cả môn học</option>
                  {subjects.map((subject) => (
                    <option key={subject.id} value={subject.id}>
                      {subject.name}
                    </option>
                  ))}
                </select>
              </label>
              <label className="flex items-center gap-2 rounded-lg border px-3 py-1.5 text-sm text-ink">
                <input
                  type="checkbox"
                  aria-label="Trộn thứ tự câu hỏi"
                  checked={shuffleQuestions}
                  onChange={(event) => setShuffleQuestions(event.target.checked)}
                />
                Trộn thứ tự câu hỏi
              </label>
            </div>
          }
        >
          Thư viện bộ đề
        </PageTitle>

        {error && (
          <div role="alert" className="mb-4 rounded-xl bg-destructive/10 p-3 text-sm text-destructive">
            {error}
          </div>
        )}
        {loadingSubjects ? (
          <div className="flex items-center justify-center gap-2 py-12 text-sm text-muted-foreground">
            <LoaderCircle className="size-4 animate-spin" /> Đang tải môn học…
          </div>
        ) : subjects.length === 0 ? (
          <div className="rounded-2xl border border-dashed p-10 text-center">
            <FileQuestion className="mx-auto size-9 text-muted-foreground" />
            <h2 className="mt-3 font-semibold text-ink">Chưa có môn học</h2>
            <p className="mt-1 text-sm text-muted-foreground">
              Tạo môn học và tải tài liệu lên để AI sinh bộ đề trắc nghiệm.
            </p>
            <Button asChild className="mt-4" variant="outline">
              <Link to="/subjects">Đến môn học</Link>
            </Button>
          </div>
        ) : loading ? (
          <div className="flex items-center justify-center gap-2 py-12 text-sm text-muted-foreground">
            <LoaderCircle className="size-4 animate-spin" /> Đang tải bộ đề…
          </div>
        ) : displayedQuizzes.length ? (
          <>
            <div className="overflow-x-auto">
              <table className="w-full min-w-[820px] text-left text-sm">
                <thead>
                  <tr className="border-b text-xs text-muted-foreground">
                    <th className="px-3 py-3 font-medium">Tên bộ đề</th>
                    <th className="px-3 py-3 font-medium">Câu hỏi</th>
                    <th className="px-3 py-3 font-medium">Độ khó</th>
                    <th className="px-3 py-3 font-medium">Lượt thi</th>
                    <th className="px-3 py-3 font-medium">Điểm trung bình</th>
                    <th className="px-3 py-3 font-medium">Ngày tạo</th>
                    <th className="px-3 py-3 text-right font-medium">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y">
                  {displayedQuizzes.map((quiz) => (
                    <QuizRow
                      key={quiz.id}
                      quiz={quiz}
                      onStart={() => void beginQuiz(quiz.id)}
                      starting={startingId === quiz.id}
                      onDuplicate={() => void duplicateCurrentQuiz(quiz.id)}
                      duplicating={duplicatingId === quiz.id}
                    />
                  ))}
                </tbody>
              </table>
            </div>
            {subjectId && result ? (
              <div className="mt-5 flex flex-wrap items-center justify-between gap-3 border-t pt-4">
                <p className="text-xs text-muted-foreground">
                  {totalCount} bộ đề · Trang {result.page + 1} / {Math.max(result.totalPages, 1)}
                </p>
                <div className="flex gap-2">
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setPage((current) => Math.max(0, current - 1))}
                    disabled={page === 0 || loading}
                  >
                    <ChevronLeft /> Trước
                  </Button>
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setPage((current) => current + 1)}
                    disabled={page + 1 >= result.totalPages || loading}
                  >
                    Sau <ChevronRight />
                  </Button>
                </div>
              </div>
            ) : (
              <p className="mt-4 border-t pt-3 text-xs text-muted-foreground">
                Hiển thị {totalCount} bộ đề trên tất cả môn học.
              </p>
            )}
          </>
        ) : (
          <div className="rounded-2xl border border-dashed p-10 text-center">
            <Search className="mx-auto size-8 text-muted-foreground" />
            <h2 className="mt-3 font-semibold text-ink">
              {search ? "Không tìm thấy bộ đề phù hợp" : "Chưa có bộ đề nào"}
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              {search
                ? "Thử thay đổi từ khóa hoặc chọn môn học khác."
                : "Tạo đề bằng AI từ tài liệu môn học hoặc văn bản."}
            </p>
            {!search && (
              <Button asChild className="mt-4">
                <Link to="/quiz-generator">
                  <Sparkles /> Tạo đề bằng AI
                </Link>
              </Button>
            )}
          </div>
        )}
      </SectionCard>
    </PageLayout>
  );
}

function QuizRow({
  quiz,
  onStart,
  starting,
  onDuplicate,
  duplicating,
}: {
  quiz: QuizSummary;
  onStart: () => void;
  starting: boolean;
  onDuplicate: () => void;
  duplicating: boolean;
}) {
  return (
    <tr>
      <td className="px-3 py-4">
        <p className="font-medium text-ink">{quiz.title}</p>
        <p className="mt-1 text-xs text-muted-foreground">{quiz.subjectName}</p>
      </td>
      <td className="px-3 py-4 text-ink">{quiz.questionCount}</td>
      <td className="px-3 py-4">
        <span className="rounded-full bg-muted px-2.5 py-1 text-xs">
          {difficultyLabels[quiz.difficulty] ?? quiz.difficulty}
        </span>
      </td>
      <td className="px-3 py-4 text-ink">{quiz.attemptCount}</td>
      <td className="px-3 py-4 text-ink">
        {quiz.averageScore === null ? "—" : quiz.averageScore.toFixed(2) + " / 10"}
      </td>
      <td className="px-3 py-4 text-muted-foreground">
        {new Date(quiz.createdAt).toLocaleDateString("vi-VN")}
      </td>
      <td className="px-3 py-4 text-right">
        <div className="inline-flex items-center gap-1">
          <Button
            size="sm"
            onClick={onStart}
            disabled={starting}
            aria-label={`Làm bài ${quiz.title}`}
          >
            {starting ? <LoaderCircle className="animate-spin" /> : <Play />}
            Làm bài
          </Button>
          <Button asChild variant="ghost" size="sm">
            <Link to="/quizzes/$id" params={{ id: quiz.id }}>
              Chi tiết <ArrowRight />
            </Link>
          </Button>
          <Button
            variant="outline"
            size="sm"
            onClick={onDuplicate}
            disabled={duplicating}
            aria-label={`Sao chép đề ${quiz.title}`}
          >
            {duplicating ? <LoaderCircle className="animate-spin" /> : <Copy />}
            {duplicating ? "Đang sao chép…" : "Sao chép đề"}
          </Button>
        </div>
      </td>
    </tr>
  );
}
