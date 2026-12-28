import { Input } from "@/components/ui/input";
import {
  MAX_QUESTION_COUNT,
  MIN_QUESTION_COUNT,
  QUESTION_COUNT_PRESETS,
} from "@/lib/study-preferences";

export const SINGLE_BATCH_THRESHOLD = 25;

export function parseQuestionCount(value: string, max = MAX_QUESTION_COUNT): number {
  const parsed = Number.parseInt(value, 10);
  if (Number.isNaN(parsed)) return 5;
  return Math.min(max, Math.max(MIN_QUESTION_COUNT, parsed));
}

export function QuestionCountField({
  value,
  onChange,
  max = MAX_QUESTION_COUNT,
  disabled = false,
}: {
  value: number;
  onChange: (next: number) => void;
  max?: number;
  disabled?: boolean;
}) {
  const visiblePresets = QUESTION_COUNT_PRESETS.filter((preset) => preset <= max);
  return (
    <div className="space-y-2 text-sm font-medium text-ink">
      <div className="flex items-center justify-between gap-2">
        <label htmlFor="question-count-input">Số câu hỏi</label>
        <span className="text-xs font-normal text-muted-foreground">
          {MIN_QUESTION_COUNT}–{max} câu
        </span>
      </div>
      <div className="flex flex-wrap gap-1.5">
        {visiblePresets.map((preset) => {
          const active = value === preset;
          return (
            <button
              key={preset}
              type="button"
              disabled={disabled}
              aria-pressed={active}
              onClick={() => onChange(preset)}
              className={`rounded-lg border px-2.5 py-1 text-xs font-semibold transition disabled:opacity-50 ${
                active
                  ? "border-primary bg-primary text-primary-foreground"
                  : "border-border bg-background text-ink hover:border-primary/50 hover:bg-accent/40"
              }`}
            >
              {preset}
            </button>
          );
        })}
      </div>
      <Input
        id="question-count-input"
        type="number"
        min={MIN_QUESTION_COUNT}
        max={max}
        value={value}
        disabled={disabled}
        aria-label="Nhập số câu hỏi tùy chọn"
        onChange={(event) => {
          if (event.target.value === "") return;
          onChange(parseQuestionCount(event.target.value, max));
        }}
      />
      {value > SINGLE_BATCH_THRESHOLD && (
        <p className="text-xs font-normal text-muted-foreground">
          Đề trên {SINGLE_BATCH_THRESHOLD} câu sẽ tự động sinh theo 2 đợt và gộp thành 1 bộ đề duy
          nhất (khoảng 30–70 giây).
        </p>
      )}
    </div>
  );
}
