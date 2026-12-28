package vn.studyassistant.export.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

final class PdfRichText {

	enum ScriptPosition {
		NORMAL, SUPERSCRIPT, SUBSCRIPT
	}

	record TextSpan(String text, boolean bold, boolean italic, boolean underline, ScriptPosition script) {
		boolean sameStyle(TextSpan other) {
			return bold == other.bold
					&& italic == other.italic
					&& underline == other.underline
					&& script == other.script;
		}
	}

	record StyledLine(List<TextSpan> spans) {
		boolean isEmpty() {
			for (TextSpan span : spans) {
				if (!span.text().isEmpty()) {
					return false;
				}
			}
			return true;
		}
	}

	private PdfRichText() {
	}

	static String stripTags(String raw, boolean richText) {
		if (raw == null || raw.isEmpty()) {
			return "";
		}
		if (!richText) {
			return raw;
		}
		List<List<TextSpan>> paragraphs = parseParagraphs(raw, true, false, false, false, UnaryOperator.identity());
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < paragraphs.size(); i++) {
			if (i > 0) {
				out.append(' ');
			}
			for (TextSpan span : paragraphs.get(i)) {
				out.append(span.text());
			}
		}
		return out.toString().replaceAll("\\s{2,}", " ").trim();
	}

	static List<List<TextSpan>> parseParagraphs(
			String raw,
			boolean richText,
			boolean baseBold,
			boolean baseItalic,
			boolean baseUnderline,
			UnaryOperator<String> sanitizer) {
		List<List<TextSpan>> paragraphs = new ArrayList<>();
		if (raw == null || raw.isEmpty()) {
			paragraphs.add(List.of());
			return paragraphs;
		}

		if (!richText) {
			String clean = sanitizer.apply(raw);
			String[] parts = clean.split("\\R", -1);
			for (String part : parts) {
				List<TextSpan> line = new ArrayList<>();
				if (!part.isEmpty()) {
					line.add(new TextSpan(part, baseBold, baseItalic, baseUnderline, ScriptPosition.NORMAL));
				}
				paragraphs.add(line);
			}
			return paragraphs;
		}

		int boldDepth = 0;
		int italicDepth = 0;
		int underlineDepth = 0;
		int supDepth = 0;
		int subDepth = 0;

		List<TextSpan> currentParagraph = new ArrayList<>();
		StringBuilder buffer = new StringBuilder();

		int i = 0;
		int len = raw.length();
		while (i < len) {
			char ch = raw.charAt(i);
			if (ch == '<') {
				int closeIdx = raw.indexOf('>', i + 1);
				if (closeIdx > i) {
					String tagToken = raw.substring(i + 1, closeIdx).trim().toLowerCase(Locale.ROOT);
					if (isAllowedTag(tagToken)) {
						flushBuffer(buffer, currentParagraph, paragraphs, sanitizer,
								baseBold || boldDepth > 0,
								baseItalic || italicDepth > 0,
								baseUnderline || underlineDepth > 0,
								resolveScript(supDepth, subDepth));
						switch (tagToken) {
							case "b", "strong" -> boldDepth++;
							case "/b", "/strong" -> boldDepth = Math.max(0, boldDepth - 1);
							case "i", "em" -> italicDepth++;
							case "/i", "/em" -> italicDepth = Math.max(0, italicDepth - 1);
							case "u" -> underlineDepth++;
							case "/u" -> underlineDepth = Math.max(0, underlineDepth - 1);
							case "sup" -> supDepth++;
							case "/sup" -> supDepth = Math.max(0, supDepth - 1);
							case "sub" -> subDepth++;
							case "/sub" -> subDepth = Math.max(0, subDepth - 1);
							case "br", "br/" -> {
								paragraphs.add(currentParagraph);
								currentParagraph = new ArrayList<>();
							}
							default -> {
								if (tagToken.startsWith("br ")) {
									paragraphs.add(currentParagraph);
									currentParagraph = new ArrayList<>();
								}
							}
						}
						i = closeIdx + 1;
						continue;
					}
				}
			}
			buffer.append(ch);
			i++;
		}

		flushBuffer(buffer, currentParagraph, paragraphs, sanitizer,
				baseBold || boldDepth > 0,
				baseItalic || italicDepth > 0,
				baseUnderline || underlineDepth > 0,
				resolveScript(supDepth, subDepth));
		paragraphs.add(currentParagraph);
		return paragraphs;
	}

	private static boolean isAllowedTag(String token) {
		return switch (token) {
			case "b", "/b", "strong", "/strong",
					"i", "/i", "em", "/em",
					"u", "/u",
					"sup", "/sup",
					"sub", "/sub",
					"br", "br/" -> true;
			default -> token.equals("br /");
		};
	}

	private static ScriptPosition resolveScript(int supDepth, int subDepth) {
		if (supDepth > 0) {
			return ScriptPosition.SUPERSCRIPT;
		}
		if (subDepth > 0) {
			return ScriptPosition.SUBSCRIPT;
		}
		return ScriptPosition.NORMAL;
	}

	private static void flushBuffer(
			StringBuilder buffer,
			List<TextSpan> currentParagraph,
			List<List<TextSpan>> paragraphs,
			UnaryOperator<String> sanitizer,
			boolean bold,
			boolean italic,
			boolean underline,
			ScriptPosition script) {
		if (buffer.isEmpty()) {
			return;
		}
		String decoded = unescapeEntities(buffer.toString());
		buffer.setLength(0);
		String sanitized = sanitizer.apply(decoded);
		String[] lines = sanitized.split("\\R", -1);
		for (int idx = 0; idx < lines.length; idx++) {
			if (idx > 0) {
				paragraphs.add(new ArrayList<>(currentParagraph));
				currentParagraph.clear();
			}
			String segment = lines[idx];
			if (!segment.isEmpty()) {
				appendSpan(currentParagraph, new TextSpan(segment, bold, italic, underline, script));
			}
		}
	}

	static void appendSpan(List<TextSpan> target, TextSpan span) {
		if (span.text().isEmpty()) {
			return;
		}
		if (!target.isEmpty()) {
			TextSpan last = target.get(target.size() - 1);
			if (last.sameStyle(span)) {
				target.set(target.size() - 1,
						new TextSpan(last.text() + span.text(), last.bold(), last.italic(), last.underline(),
								last.script()));
				return;
			}
		}
		target.add(span);
	}

	private static String unescapeEntities(String text) {
		if (!text.contains("&")) {
			return text;
		}
		return text
				.replace("&nbsp;", " ")
				.replace("&quot;", "\"")
				.replace("&gt;", ">")
				.replace("&lt;", "<")
				.replace("&amp;", "&");
	}
}
