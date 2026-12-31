package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

class PdfPageSlicerTest {

	private byte[] createEmptyPdf(int pageCount) throws Exception {
		try (PDDocument doc = new PDDocument();
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			for (int i = 0; i < pageCount; i++) {
				doc.addPage(new PDPage());
			}
			doc.save(out);
			return out.toByteArray();
		}
	}

	@Test
	void skipsSlicingForSmallPdfsBelowThreshold() throws Exception {
		byte[] smallPdf = createEmptyPdf(10);
		assertThat(PdfPageSlicer.sliceForBatches(smallPdf, 2, null)).isEmpty();
	}

	@Test
	void slicesLargePdfIntoCompactDisjointBatchPdfs() throws Exception {
		byte[] largePdf = createEmptyPdf(44);
		List<PdfPageSlicer.PdfSlice> slices = PdfPageSlicer.sliceForBatches(largePdf, 2, null);

		assertThat(slices).hasSize(2);
		PdfPageSlicer.PdfSlice first = slices.get(0);
		PdfPageSlicer.PdfSlice second = slices.get(1);
		assertThat(first.endPage()).isLessThan(second.startPage());

		try (PDDocument doc1 = Loader.loadPDF(first.pdfBytes());
				PDDocument doc2 = Loader.loadPDF(second.pdfBytes())) {
			assertThat(doc1.getNumberOfPages()).isLessThanOrEqualTo(PdfPageSlicer.PAGES_PER_BATCH);
			assertThat(doc2.getNumberOfPages()).isLessThanOrEqualTo(PdfPageSlicer.PAGES_PER_BATCH);
		}
	}
}
