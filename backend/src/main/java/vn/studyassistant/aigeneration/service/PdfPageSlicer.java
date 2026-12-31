package vn.studyassistant.aigeneration.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Slices large PDFs (>28 pages) into compact per-batch PDFs using Apache PDFBox
 * so Gemini receives ~6–12k tokens instead of the entire 90k+ token document.
 */
final class PdfPageSlicer {
	private static final Logger logger = LoggerFactory.getLogger(PdfPageSlicer.class);
	static final int SLICE_THRESHOLD_PAGES = 28;
	static final int PAGES_PER_BATCH = 18;

	record PdfSlice(byte[] pdfBytes, int startPage, int endPage, int totalPages, String label) {
	}

	private PdfPageSlicer() {
	}

	static List<PdfSlice> sliceForBatches(byte[] pdfBytes, int batchCount, String focus) {
		if (pdfBytes == null || pdfBytes.length < 64 || batchCount <= 0) {
			return List.of();
		}
		try (PDDocument source = Loader.loadPDF(pdfBytes)) {
			int totalPages = source.getNumberOfPages();
			if (totalPages <= SLICE_THRESHOLD_PAGES) {
				return List.of();
			}
			List<int[]> ranges = resolvePageRanges(source, totalPages, batchCount, focus);
			if (ranges.isEmpty()) {
				return List.of();
			}
			List<PdfSlice> slices = new ArrayList<>(ranges.size());
			for (int[] range : ranges) {
				int start = Math.max(1, Math.min(totalPages, range[0]));
				int end = Math.max(start, Math.min(totalPages, range[1]));
				try (PDDocument sliceDoc = new PDDocument();
						ByteArrayOutputStream out = new ByteArrayOutputStream()) {
					for (int p = start; p <= end; p++) {
						sliceDoc.importPage(source.getPage(p - 1));
					}
					sliceDoc.save(out);
					String label = "trang " + start + "–" + end + " / " + totalPages;
					slices.add(new PdfSlice(out.toByteArray(), start, end, totalPages, label));
				}
			}
			logger.info("PdfPageSlicer sliced {} pages ({} KB) into {} slice(s) (focus={})",
					totalPages, pdfBytes.length / 1024, slices.size(),
					focus == null || focus.isBlank() ? "none" : focus.strip());
			return slices;
		} catch (Exception exception) {
			logger.debug("PdfPageSlicer skipped slicing ({})", exception.getMessage());
			return List.of();
		}
	}

	private static List<int[]> resolvePageRanges(PDDocument source, int totalPages, int batchCount, String focus) {
		if (focus != null && !focus.isBlank()) {
			List<int[]> focusRanges = buildFocusRanges(source, totalPages, batchCount, focus);
			if (!focusRanges.isEmpty()) {
				return focusRanges;
			}
		}
		return buildEvenRanges(totalPages, batchCount);
	}

	private static List<int[]> buildFocusRanges(PDDocument source, int totalPages, int batchCount, String focus) {
		String[] rawTerms = focus.split("[,;\\n]+");
		List<String> terms = new ArrayList<>();
		for (String term : rawTerms) {
			String trimmed = term.strip().toLowerCase(Locale.ROOT);
			if (trimmed.length() >= 2) {
				terms.add(trimmed);
			}
		}
		if (terms.isEmpty()) {
			return List.of();
		}
		List<Integer> matchedPages = new ArrayList<>();
		PDFTextStripper stripper = new PDFTextStripper();
		for (int p = 1; p <= totalPages; p++) {
			try {
				stripper.setStartPage(p);
				stripper.setEndPage(p);
				String text = stripper.getText(source);
				if (text == null) {
					continue;
				}
				String lower = text.toLowerCase(Locale.ROOT);
				for (String term : terms) {
					if (lower.contains(term)) {
						matchedPages.add(p);
						break;
					}
				}
			} catch (IOException ignored) {
				// Skip unreadable page
			}
		}
		if (matchedPages.isEmpty()) {
			return List.of();
		}

		// Expand matched pages into contiguous windows up to PAGES_PER_BATCH
		Set<String> seen = new LinkedHashSet<>();
		List<int[]> windows = new ArrayList<>(batchCount);
		int stride = Math.max(1, matchedPages.size() / batchCount);
		for (int b = 0; b < batchCount; b++) {
			int anchorIdx = Math.min(matchedPages.size() - 1, b * stride);
			int anchor = matchedPages.get(anchorIdx);
			int start = Math.max(1, anchor - 2);
			int end = Math.min(totalPages, start + PAGES_PER_BATCH - 1);
			if (end - start + 1 < PAGES_PER_BATCH) {
				start = Math.max(1, end - PAGES_PER_BATCH + 1);
			}
			String key = start + "-" + end;
			if (seen.add(key)) {
				windows.add(new int[] { start, end });
			}
		}
		// Pad to batchCount by advancing from the last window if needed
		while (windows.size() < batchCount) {
			int[] last = windows.getLast();
			int nextStart = Math.min(totalPages, last[1] + 1);
			if (nextStart > totalPages) {
				windows.add(new int[] { last[0], last[1] });
				continue;
			}
			int nextEnd = Math.min(totalPages, nextStart + PAGES_PER_BATCH - 1);
			windows.add(new int[] { nextStart, nextEnd });
		}
		return windows;
	}

	private static List<int[]> buildEvenRanges(int totalPages, int batchCount) {
		int firstContent = totalPages > 40 ? 2 : 1;
		int usable = totalPages - firstContent + 1;
		List<int[]> ranges = new ArrayList<>(batchCount);
		for (int b = 0; b < batchCount; b++) {
			int segStart = firstContent + (usable * b) / batchCount;
			int segEnd = (b == batchCount - 1) ? totalPages : firstContent + (usable * (b + 1)) / batchCount - 1;
			int segLen = Math.max(1, segEnd - segStart + 1);
			int winLen = Math.min(PAGES_PER_BATCH, segLen);
			int start;
			if (batchCount == 1) {
				start = segStart + Math.max(0, (segLen - winLen) / 2);
			} else if (b == 0) {
				start = segStart;
			} else if (b == batchCount - 1) {
				start = Math.max(segStart, segEnd - winLen + 1);
			} else {
				start = segStart + Math.max(0, (segLen - winLen) / 2);
			}
			int end = Math.min(totalPages, start + winLen - 1);
			ranges.add(new int[] { start, end });
		}
		return ranges;
	}
}
