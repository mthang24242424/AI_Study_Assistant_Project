const EOCD_SIGNATURE = 0x06054b50;
const CENTRAL_DIR_SIGNATURE = 0x02014b50;
const LOCAL_FILE_SIGNATURE = 0x04034b50;

interface ZipEntryLocation {
  compressionMethod: number;
  compressedSize: number;
  localHeaderOffset: number;
}

function findCentralEntry(view: DataView, bytes: Uint8Array, targetName: string): ZipEntryLocation | null {
  const minEocdOffset = Math.max(0, bytes.length - 65557);
  let eocdOffset = -1;
  for (let offset = bytes.length - 22; offset >= minEocdOffset; offset--) {
    if (view.getUint32(offset, true) === EOCD_SIGNATURE) {
      eocdOffset = offset;
      break;
    }
  }
  if (eocdOffset === -1) return null;

  const totalEntries = view.getUint16(eocdOffset + 10, true);
  let cursor = view.getUint32(eocdOffset + 16, true);
  const decoder = new TextDecoder("utf-8");

  for (let i = 0; i < totalEntries && cursor + 46 <= bytes.length; i++) {
    if (view.getUint32(cursor, true) !== CENTRAL_DIR_SIGNATURE) break;
    const compressionMethod = view.getUint16(cursor + 10, true);
    const compressedSize = view.getUint32(cursor + 20, true);
    const nameLen = view.getUint16(cursor + 28, true);
    const extraLen = view.getUint16(cursor + 30, true);
    const commentLen = view.getUint16(cursor + 32, true);
    const localHeaderOffset = view.getUint32(cursor + 42, true);

    const nameStart = cursor + 46;
    const name = decoder.decode(bytes.subarray(nameStart, nameStart + nameLen));
    if (name === targetName) {
      return { compressionMethod, compressedSize, localHeaderOffset };
    }
    cursor = nameStart + nameLen + extraLen + commentLen;
  }
  return null;
}

async function decompressEntry(
  bytes: Uint8Array,
  view: DataView,
  entry: ZipEntryLocation,
): Promise<string> {
  const offset = entry.localHeaderOffset;
  if (offset + 30 > bytes.length || view.getUint32(offset, true) !== LOCAL_FILE_SIGNATURE) {
    throw new Error("Cấu trúc tệp DOCX không hợp lệ.");
  }
  const nameLen = view.getUint16(offset + 26, true);
  const extraLen = view.getUint16(offset + 28, true);
  const dataStart = offset + 30 + nameLen + extraLen;
  const compressedSlice = bytes.slice(dataStart, dataStart + entry.compressedSize);

  if (entry.compressionMethod === 0) {
    return new TextDecoder("utf-8").decode(compressedSlice);
  }
  if (entry.compressionMethod === 8) {
    if (typeof DecompressionStream === "undefined") {
      throw new Error("Trình duyệt không hỗ trợ giải nén DOCX trực tiếp.");
    }
    const stream = new Blob([compressedSlice])
      .stream()
      .pipeThrough(new DecompressionStream("deflate-raw"));
    return await new Response(stream).text();
  }
  throw new Error("Định dạng nén bên trong DOCX không được hỗ trợ.");
}

function xmlToPlainText(xml: string): string {
  const parsed = new DOMParser().parseFromString(xml, "application/xml");
  if (parsed.querySelector("parsererror")) {
    throw new Error("Không thể phân tích nội dung XML của tệp DOCX.");
  }
  const paragraphs = Array.from(parsed.getElementsByTagName("w:p"));
  const lines: string[] = [];
  for (const paragraph of paragraphs) {
    const runs = Array.from(paragraph.getElementsByTagName("w:t"));
    const line = runs.map((node) => node.textContent ?? "").join("").trim();
    if (line) lines.push(line);
  }
  if (lines.length > 0) return lines.join("\n");
  return (parsed.documentElement.textContent ?? "").trim();
}

export async function extractDocxText(file: File): Promise<string> {
  const buffer = await file.arrayBuffer();
  const bytes = new Uint8Array(buffer);
  const view = new DataView(buffer);
  const entry = findCentralEntry(view, bytes, "word/document.xml");
  if (!entry) {
    throw new Error("Tệp DOCX không hợp lệ hoặc không chứa nội dung văn bản.");
  }
  const xml = await decompressEntry(bytes, view, entry);
  const text = xmlToPlainText(xml).trim();
  if (!text) {
    throw new Error("Tệp DOCX không có nội dung văn bản để tạo câu hỏi.");
  }
  return text;
}
