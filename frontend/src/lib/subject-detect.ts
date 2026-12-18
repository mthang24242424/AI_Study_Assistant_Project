import { apiClient } from "@/lib/api-client";
import { MAX_DOCUMENT_FILE_SIZE } from "@/lib/document-helpers";
import { extractDocxText } from "@/lib/docx-extractor";
import type { Subject } from "@/types/subject";

export interface SubjectDetectionResult {
  matched_subject_id: string | null;
  suggested_subject_name: string;
  field: string;
  confidence: "HIGH" | "MEDIUM" | "LOW";
  source: "AI" | "KEYWORD";
  reason: string;
}

const DOMAIN_RULES: { subjectName: string; field: string; keywords: string[] }[] = [
  {
    subjectName: "Khoa học môi trường",
    field: "Môi trường & Sinh thái",
    keywords: ["rừng ngập mặn", "sinh thái", "biến đổi khí hậu", "môi trường", "đa dạng sinh học", "bảo tồn", "ven biển"],
  },
  {
    subjectName: "Cơ sở dữ liệu",
    field: "Công nghệ thông tin",
    keywords: ["sql", "chuẩn hóa", "1nf", "2nf", "3nf", "bcnf", "khóa chính", "khóa ngoại", "acid", "transaction", "database", "cơ sở dữ liệu"],
  },
  {
    subjectName: "Mạng máy tính",
    field: "Công nghệ thông tin",
    keywords: ["osi", "tcp/ip", "tcp", "udp", "dns", "http", "https", "ip", "router", "mạng máy tính", "giao thức"],
  },
  {
    subjectName: "Cấu trúc dữ liệu & Giải thuật",
    field: "Khoa học máy tính",
    keywords: ["quick sort", "merge sort", "binary search", "stack", "queue", "heap", "hash table", "thuật toán", "cấu trúc dữ liệu"],
  },
  {
    subjectName: "Lập trình JavaScript",
    field: "Công nghệ thông tin",
    keywords: ["javascript", "const", "let", "promise", "dom", "queryselector", "async", "typescript", "react"],
  },
  {
    subjectName: "Lập trình Python",
    field: "Công nghệ thông tin",
    keywords: ["python", "indentation", "list comprehension", "dictionary", "tuple", "pandas", "numpy"],
  },
  {
    subjectName: "Toán học",
    field: "Toán học & Khoa học cơ bản",
    keywords: ["đạo hàm", "tích phân", "ma trận", "xác suất", "thống kê", "phương trình", "hàm số", "giải tích", "đại số"],
  },
  {
    subjectName: "Kinh tế học",
    field: "Kinh tế & Quản trị",
    keywords: ["cung cầu", "lạm phát", "gdp", "thị trường", "tài chính", "kế toán", "quản trị", "marketing"],
  },
  {
    subjectName: "Sinh học",
    field: "Khoa học tự nhiên",
    keywords: ["sinh học", "sinh hoc", "tế bào", "di truyền", "adn", "arn", "quang hợp", "tiêu hóa", "hô hấp", "enzyme", "vi sinh"],
  },
  {
    subjectName: "Vật lý",
    field: "Khoa học tự nhiên",
    keywords: ["vật lý", "vat ly", "động lực học", "điện từ", "quang học", "nhiệt động", "lực hấp dẫn", "vận tốc", "gia tốc"],
  },
  {
    subjectName: "Hóa học",
    field: "Khoa học tự nhiên",
    keywords: ["hóa học", "hoa hoc", "nguyên tử", "phân tử", "phản ứng", "axit", "bazơ", "oxi hóa", "bảng tuần hoàn"],
  },
  {
    subjectName: "Lịch sử",
    field: "Khoa học xã hội",
    keywords: ["lịch sử", "lich su", "chiến tranh", "cách mạng", "triều đại", "thế kỷ", "khởi nghĩa"],
  },
  {
    subjectName: "Địa lý",
    field: "Khoa học xã hội",
    keywords: ["địa lý", "dia ly", "khí hậu", "địa hình", "dân số", "kinh tế vùng", "đồng bằng"],
  },
  {
    subjectName: "Ngữ văn",
    field: "Khoa học xã hội & Nhân văn",
    keywords: ["ngữ văn", "ngu van", "văn học", "tác phẩm", "nghị luận", "thơ ca", "truyện ngắn"],
  },
  {
    subjectName: "Tiếng Anh",
    field: "Ngoại ngữ",
    keywords: ["grammar", "vocabulary", "tense", "reading comprehension", "ielts", "toeic", "english", "tiếng anh", "tieng anh"],
  },
];

function cleanFileNameToSubject(fileName: string): string {
  const base = fileName
    .replace(/\.(pdf|docx|txt)$/i, "")
    .replace(/[-_]+\d{8,}$/g, "")
    .replace(/[_-]+/g, " ")
    .trim();
  if (!base) return "Tài liệu học tập mới";
  return (base.charAt(0).toUpperCase() + base.slice(1)).slice(0, 60);
}

export function detectSubjectLocally(
  fileName: string,
  text: string,
  subjects: Subject[],
): SubjectDetectionResult {
  const normalizedName = fileName.replace(/[_-]+/g, " ");
  const haystack = `${normalizedName}\n${text.slice(0, 3500)}`.toLowerCase();

  let bestRule: (typeof DOMAIN_RULES)[number] | null = null;
  let bestScore = 0;
  for (const rule of DOMAIN_RULES) {
    let score = 0;
    for (const keyword of rule.keywords) {
      if (haystack.includes(keyword)) score += 1;
    }
    if (score > bestScore) {
      bestScore = score;
      bestRule = rule;
    }
  }

  let bestSubject: Subject | null = null;
  let bestSubjectScore = 0;
  for (const subject of subjects) {
    let score = 0;
    const nameLower = subject.name.toLowerCase();
    if (haystack.includes(nameLower)) score += 4;
    for (const token of nameLower.split(/[\s,&/-]+/)) {
      if (token.length >= 3 && haystack.includes(token)) score += 2;
    }
    if (bestRule && nameLower.includes(bestRule.subjectName.toLowerCase())) {
      score += 3;
    }
    if (score > bestSubjectScore) {
      bestSubjectScore = score;
      bestSubject = subject;
    }
  }

  if (bestSubject && bestSubjectScore >= 2) {
    const field = bestRule?.field ?? bestSubject.name;
    return {
      matched_subject_id: bestSubject.id,
      suggested_subject_name: bestSubject.name,
      field,
      confidence: "MEDIUM",
      source: "KEYWORD",
      reason: `Khớp với môn học “${bestSubject.name}” dựa trên nội dung tài liệu.`,
    };
  }

  if (bestRule && bestScore > 0) {
    return {
      matched_subject_id: null,
      suggested_subject_name: bestRule.subjectName,
      field: bestRule.field,
      confidence: "MEDIUM",
      source: "KEYWORD",
      reason: `Nhận diện chủ đề thuộc lĩnh vực ${bestRule.field}.`,
    };
  }

  return {
    matched_subject_id: null,
    suggested_subject_name: cleanFileNameToSubject(fileName),
    field: "Kiến thức chuyên ngành",
    confidence: "LOW",
    source: "KEYWORD",
    reason: "Gợi ý tên môn học theo tên tệp tài liệu.",
  };
}

export async function detectSubjectFromFile(
  file: File,
  subjects: Subject[],
): Promise<{ detection: SubjectDetectionResult; extractedDocxText?: string }> {
  const lower = file.name.toLowerCase();
  let extractedDocxText: string | undefined;
  let localText = "";

  const form = new FormData();
  form.append("fileName", file.name);

  if (lower.endsWith(".docx")) {
    extractedDocxText = await extractDocxText(file);
    localText = extractedDocxText;
    form.append("text", extractedDocxText.slice(0, 3500));
  } else if (file.size > MAX_DOCUMENT_FILE_SIZE) {
    return {
      detection: detectSubjectLocally(file.name, "", subjects),
    };
  } else {
    form.append("file", file);
    if (lower.endsWith(".txt")) {
      try {
        localText = (await file.text()).slice(0, 3500);
      } catch {
        localText = "";
      }
    }
  }

  try {
    const response = await apiClient.post<SubjectDetectionResult>("/subjects/detect", form, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    return {
      detection: response.data,
      ...(extractedDocxText !== undefined ? { extractedDocxText } : {}),
    };
  } catch {
    return {
      detection: detectSubjectLocally(file.name, localText, subjects),
      ...(extractedDocxText !== undefined ? { extractedDocxText } : {}),
    };
  }
}
