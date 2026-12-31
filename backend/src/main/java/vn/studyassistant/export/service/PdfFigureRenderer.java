package vn.studyassistant.export.service;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDPageContentStream;

import com.fasterxml.jackson.databind.JsonNode;

import vn.studyassistant.aigeneration.service.AIResponseValidator;

/**
 * Pure Apache PDFBox vector renderer for structured Math figures
 * (function_graph, variation_table, geometry).
 */
final class PdfFigureRenderer {
	private static final Color BORDER = new Color(203, 213, 225);
	private static final Color GRID = new Color(241, 245, 249);
	private static final Color AXIS = new Color(51, 65, 85);
	private static final Color CURVE = new Color(37, 99, 235);
	private static final Color[] EXTRA_CURVE_COLORS = new Color[] {
			new Color(5, 150, 105),
			new Color(217, 119, 6),
			new Color(220, 38, 38),
			new Color(124, 58, 237)
	};
	private static final Color SHADE_FILL = new Color(224, 231, 255);
	private static final Color ASYMPTOTE = new Color(220, 38, 38);
	private static final Color POINT = new Color(15, 23, 42);
	private static final Color LABEL = new Color(30, 41, 59);
	private static final Color CAPTION = new Color(75, 85, 99);
	private static final Color HEADER_BG = new Color(248, 250, 252);
	private static final Color GEOM_STROKE = new Color(30, 41, 59);

	private static final float[] DASH_PATTERN = new float[] { 4f, 3f };
	private static final float[] NO_DASH = new float[0];
	private static final float CAPTION_SIZE = 8.2f;
	private static final float CAPTION_HEIGHT = 16f;
	private static final float LEGEND_HEIGHT = 12f;

	private record ExtraCurve(String expression, String label, boolean dashed) {
	}

	interface RichTextHelper {
		float width(String text, float size) throws IOException;

		void draw(String text, float x, float y, float size, Color color, boolean bold, boolean italic)
				throws IOException;
	}

	private PdfFigureRenderer() {
	}

	static boolean isRenderable(JsonNode figure) {
		if (figure == null || figure.isNull() || !figure.isObject()) {
			return false;
		}
		String type = figure.path("type").asText("").trim();
		return switch (type) {
			case "function_graph" -> !figure.path("expression").asText("").isBlank();
			case "variation_table" -> {
				JsonNode xVals = figure.get("x_values");
				JsonNode yVals = figure.get("y_values");
				yield xVals != null && xVals.isArray() && xVals.size() >= 2
						&& yVals != null && yVals.isArray() && yVals.size() >= 2;
			}
			case "geometry" -> {
				JsonNode verts = figure.has("vertices") ? figure.get("vertices") : figure.get("points");
				JsonNode segs = figure.get("segments");
				JsonNode circles = figure.get("circles");
				boolean hasVerts = verts != null && verts.isArray() && verts.size() >= 2;
				boolean hasShapes = (segs != null && segs.isArray() && segs.size() >= 1)
						|| (circles != null && circles.isArray() && circles.size() >= 1);
				yield hasVerts && hasShapes;
			}
			default -> false;
		};
	}

	static float measureHeight(JsonNode figure) {
		if (!isRenderable(figure)) {
			return 0f;
		}
		String type = figure.path("type").asText("").trim();
		float base = switch (type) {
			case "function_graph" -> hasExtraLabels(figure) ? 144f + LEGEND_HEIGHT : 144f;
			case "variation_table" -> 86f;
			case "geometry" -> 138f;
			default -> 0f;
		};
		if (base <= 0f) {
			return 0f;
		}
		String caption = safeText(figure.get("caption"));
		return caption.isBlank() ? base : base + CAPTION_HEIGHT;
	}

	static void draw(PDPageContentStream stream, JsonNode figure, float x, float topY, float maxWidth,
			RichTextHelper text) throws IOException {
		if (!isRenderable(figure)) {
			return;
		}
		String type = figure.path("type").asText("").trim();
		float bottomAfterShape = topY;
		switch (type) {
			case "function_graph" -> bottomAfterShape = drawFunctionGraph(stream, figure, x, topY, maxWidth, text);
			case "variation_table" -> bottomAfterShape = drawVariationTable(stream, figure, x, topY, maxWidth, text);
			case "geometry" -> bottomAfterShape = drawGeometry(stream, figure, x, topY, maxWidth, text);
			default -> {
				return;
			}
		}
		String caption = safeText(figure.get("caption"));
		if (!caption.isBlank()) {
			String clean = AIResponseValidator.sanitizeDisplayText(caption);
			float cw = text.width(clean, CAPTION_SIZE);
			float cx = x + Math.max(0f, (maxWidth - cw) / 2f);
			text.draw(clean, cx, bottomAfterShape - 11f, CAPTION_SIZE, CAPTION, false, true);
		}
		stream.setLineDashPattern(NO_DASH, 0f);
	}

	private static float drawFunctionGraph(PDPageContentStream stream, JsonNode fig, float x, float topY,
			float maxWidth, RichTextHelper text) throws IOException {
		float boxW = Math.min(maxWidth, 235f);
		float boxH = 136f;
		float boxX = x + (maxWidth - boxW) / 2f;
		float boxBottom = topY - boxH;
		float pad = 12f;
		float plotLeft = boxX + pad;
		float plotRight = boxX + boxW - pad;
		float plotBottom = boxBottom + pad;
		float plotTop = topY - pad;
		float plotW = plotRight - plotLeft;
		float plotH = plotTop - plotBottom;

		double xMin = readNumber(fig.get("x_min"), -4.0);
		double xMax = readNumber(fig.get("x_max"), 4.0);
		double yMin = readNumber(fig.get("y_min"), -4.0);
		double yMax = readNumber(fig.get("y_max"), 4.0);
		if (xMax <= xMin) {
			xMin = -4.0;
			xMax = 4.0;
		}
		if (yMax <= yMin) {
			yMin = -4.0;
			yMax = 4.0;
		}

		// Background and border
		stream.setNonStrokingColor(Color.WHITE);
		stream.addRect(boxX, boxBottom, boxW, boxH);
		stream.fill();
		stream.setStrokingColor(BORDER);
		stream.setLineWidth(0.6f);
		stream.addRect(boxX, boxBottom, boxW, boxH);
		stream.stroke();

		// Integer grid lines
		stream.setStrokingColor(GRID);
		stream.setLineWidth(0.45f);
		int gxStart = (int) Math.ceil(xMin);
		int gxEnd = (int) Math.floor(xMax);
		int gxStep = Math.max(1, (int) Math.ceil((xMax - xMin) / 8.0));
		int firstTickX = gxStart;
		while (firstTickX <= gxEnd && Math.floorMod(firstTickX, gxStep) != 0) {
			firstTickX++;
		}
		for (int gx = firstTickX; gx <= gxEnd; gx += gxStep) {
			float px = mapX(gx, xMin, xMax, plotLeft, plotW);
			line(stream, px, plotBottom, px, plotTop);
		}
		int gyStart = (int) Math.ceil(yMin);
		int gyEnd = (int) Math.floor(yMax);
		int gyStep = Math.max(1, (int) Math.ceil((yMax - yMin) / 6.0));
		int firstTickY = gyStart;
		while (firstTickY <= gyEnd && Math.floorMod(firstTickY, gyStep) != 0) {
			firstTickY++;
		}
		for (int gy = firstTickY; gy <= gyEnd; gy += gyStep) {
			float py = mapY(gy, yMin, yMax, plotBottom, plotH);
			line(stream, plotLeft, py, plotRight, py);
		}

		// Optional shaded region between main curve and first extra curve (or Ox)
		List<ExtraCurve> extraCurves = parseExtraCurves(fig);
		String expr = fig.path("expression").asText("").trim();
		JsonNode shadeNode = fig.get("shade_x_range");
		if (shadeNode != null && shadeNode.isArray() && shadeNode.size() == 2
				&& shadeNode.get(0).isNumber() && shadeNode.get(1).isNumber()) {
			double sa = Math.max(xMin, shadeNode.get(0).asDouble());
			double sb = Math.min(xMax, shadeNode.get(1).asDouble());
			if (sa < sb) {
				String lowerExpr = extraCurves.isEmpty() ? null : extraCurves.getFirst().expression();
				drawShadedRegion(stream, expr, lowerExpr, sa, sb, xMin, xMax, yMin, yMax,
						plotLeft, plotBottom, plotW, plotH);
			}
		}

		// Axes
		stream.setStrokingColor(AXIS);
		stream.setLineWidth(0.75f);
		boolean hasOriginX = xMin <= 0 && xMax >= 0;
		boolean hasOriginY = yMin <= 0 && yMax >= 0;
		float axisY = hasOriginY ? mapY(0, yMin, yMax, plotBottom, plotH) : plotBottom;
		float axisX = hasOriginX ? mapX(0, xMin, xMax, plotLeft, plotW) : plotLeft;

		// X-axis + arrowhead
		line(stream, plotLeft - 2f, axisY, plotRight + 4f, axisY);
		line(stream, plotRight + 1f, axisY + 2.5f, plotRight + 4.5f, axisY);
		line(stream, plotRight + 1f, axisY - 2.5f, plotRight + 4.5f, axisY);
		text.draw("x", plotRight + 5.5f, axisY - 2.5f, 7.2f, AXIS, false, true);

		// Y-axis + arrowhead
		line(stream, axisX, plotBottom - 2f, axisX, plotTop + 4f);
		line(stream, axisX - 2.5f, plotTop + 1f, axisX, plotTop + 4.5f);
		line(stream, axisX + 2.5f, plotTop + 1f, axisX, plotTop + 4.5f);
		text.draw("y", axisX + 4f, plotTop + 1f, 7.2f, AXIS, false, true);

		if (hasOriginX && hasOriginY) {
			text.draw("O", axisX - 7.5f, axisY - 7.5f, 6.8f, AXIS, false, false);
		}

		// Integer axis tick marks & labels
		stream.setStrokingColor(AXIS);
		stream.setLineWidth(0.6f);
		for (int gx = firstTickX; gx <= gxEnd; gx += gxStep) {
			if (gx == 0) {
				continue;
			}
			float px = mapX(gx, xMin, xMax, plotLeft, plotW);
			if (px < plotLeft + 5f || px > plotRight - 5f) {
				continue;
			}
			line(stream, px, axisY - 2f, px, axisY + 2f);
			String lbl = String.valueOf(gx);
			float lw = text.width(lbl, 6.0f);
			float ly = (axisY - plotBottom < 11f) ? (axisY + 3.5f) : (axisY - 8.5f);
			text.draw(lbl, px - lw / 2f, ly, 6.0f, AXIS, false, false);
		}
		for (int gy = firstTickY; gy <= gyEnd; gy += gyStep) {
			if (gy == 0) {
				continue;
			}
			float py = mapY(gy, yMin, yMax, plotBottom, plotH);
			if (py < plotBottom + 5f || py > plotTop - 5f) {
				continue;
			}
			line(stream, axisX - 2f, py, axisX + 2f, py);
			String lbl = String.valueOf(gy);
			float lw = text.width(lbl, 6.0f);
			float lx = (axisX - plotLeft < 14f) ? (axisX + 3.5f) : (axisX - lw - 3.5f);
			text.draw(lbl, lx, py - 2.2f, 6.0f, AXIS, false, false);
		}

		// Asymptotes
		stream.setStrokingColor(ASYMPTOTE);
		stream.setLineWidth(0.65f);
		stream.setLineDashPattern(DASH_PATTERN, 0f);
		JsonNode asymX = fig.get("asymptotes_x");
		if (asymX != null && asymX.isArray()) {
			for (JsonNode v : asymX) {
				if (v.isNumber()) {
					double ax = v.asDouble();
					if (ax >= xMin && ax <= xMax) {
						float px = mapX(ax, xMin, xMax, plotLeft, plotW);
						line(stream, px, plotBottom, px, plotTop);
					}
				}
			}
		}
		JsonNode asymY = fig.get("asymptotes_y");
		if (asymY != null && asymY.isArray()) {
			for (JsonNode v : asymY) {
				if (v.isNumber()) {
					double ay = v.asDouble();
					if (ay >= yMin && ay <= yMax) {
						float py = mapY(ay, yMin, yMax, plotBottom, plotH);
						line(stream, plotLeft, py, plotRight, py);
					}
				}
			}
		}
		stream.setLineDashPattern(NO_DASH, 0f);

		// Clip curves inside plot area
		int samples = 220;
		double ySpan = yMax - yMin;
		stream.saveGraphicsState();
		stream.addRect(plotLeft, plotBottom, plotW, plotH);
		stream.clip();
		drawGraphCurve(stream, expr, xMin, xMax, yMin, yMax, ySpan, samples,
				plotLeft, plotBottom, plotW, plotH, CURVE, 1.3f, false);
		for (int cIdx = 0; cIdx < extraCurves.size(); cIdx++) {
			ExtraCurve extra = extraCurves.get(cIdx);
			Color color = EXTRA_CURVE_COLORS[cIdx % EXTRA_CURVE_COLORS.length];
			drawGraphCurve(stream, extra.expression(), xMin, xMax, yMin, yMax, ySpan, samples,
					plotLeft, plotBottom, plotW, plotH, color, 1.15f, extra.dashed());
		}
		stream.restoreGraphicsState();

		// Plot points
		JsonNode points = fig.get("graph_points");
		if (points != null && points.isArray()) {
			for (JsonNode pt : points) {
				if (pt.has("x") && pt.has("y") && pt.get("x").isNumber() && pt.get("y").isNumber()) {
					double pxv = pt.get("x").asDouble();
					double pyv = pt.get("y").asDouble();
					if (pxv < xMin || pxv > xMax || pyv < yMin || pyv > yMax) {
						continue;
					}
					float px = mapX(pxv, xMin, xMax, plotLeft, plotW);
					float py = mapY(pyv, yMin, yMax, plotBottom, plotH);
					fillCircle(stream, px, py, 2.1f, POINT);
					String label = safeText(pt.get("label"));
					if (!label.isBlank()) {
						text.draw(AIResponseValidator.sanitizeDisplayText(label), px + 3.5f, py + 2.5f, 6.8f, LABEL,
								false, false);
					}
				}
			}
		}

		float bottomY = boxBottom - 4f;
		if (hasExtraLabels(extraCurves)) {
			float legendY = boxBottom - 10f;
			float gap = 12f;
			float swatchW = 10f;
			float textSize = 6.8f;
			float totalW = 0f;
			int count = 0;
			List<String> cleanLabels = new ArrayList<>();
			List<Float> labelWidths = new ArrayList<>();
			for (ExtraCurve ec : extraCurves) {
				if (ec.label().isBlank()) {
					cleanLabels.add("");
					labelWidths.add(0f);
					continue;
				}
				String clean = AIResponseValidator.sanitizeDisplayText(ec.label());
				float lw = text.width(clean, textSize);
				cleanLabels.add(clean);
				labelWidths.add(lw);
				totalW += swatchW + 3f + lw;
				count++;
			}
			if (count > 1) {
				totalW += gap * (count - 1);
			}
			float cursorX = x + Math.max(0f, (maxWidth - totalW) / 2f);
			for (int cIdx = 0; cIdx < extraCurves.size(); cIdx++) {
				String clean = cleanLabels.get(cIdx);
				if (clean.isEmpty()) {
					continue;
				}
				ExtraCurve ec = extraCurves.get(cIdx);
				Color color = EXTRA_CURVE_COLORS[cIdx % EXTRA_CURVE_COLORS.length];
				stream.setStrokingColor(color);
				stream.setLineWidth(1.2f);
				stream.setLineDashPattern(ec.dashed() ? DASH_PATTERN : NO_DASH, 0f);
				line(stream, cursorX, legendY + 2.2f, cursorX + swatchW, legendY + 2.2f);
				stream.setLineDashPattern(NO_DASH, 0f);
				text.draw(clean, cursorX + swatchW + 3f, legendY, textSize, LABEL, false, false);
				cursorX += swatchW + 3f + labelWidths.get(cIdx) + gap;
			}
			bottomY = boxBottom - 4f - LEGEND_HEIGHT;
		}

		return bottomY;
	}

	private static List<ExtraCurve> parseExtraCurves(JsonNode fig) {
		JsonNode extra = fig.get("extra_expressions");
		if (extra == null || !extra.isArray()) {
			return List.of();
		}
		List<ExtraCurve> curves = new ArrayList<>();
		for (JsonNode item : extra) {
			if (item == null || item.isNull()) {
				continue;
			}
			if (item.isTextual()) {
				String e = item.asText("").trim();
				if (!e.isEmpty()) {
					curves.add(new ExtraCurve(e, "", false));
				}
			} else if (item.isObject()) {
				String e = item.path("expression").asText("").trim();
				if (!e.isEmpty()) {
					String lbl = safeText(item.get("label")).trim();
					boolean dashed = item.path("dashed").asBoolean(false);
					curves.add(new ExtraCurve(e, lbl, dashed));
				}
			}
		}
		return curves;
	}

	private static boolean hasExtraLabels(JsonNode fig) {
		return hasExtraLabels(parseExtraCurves(fig));
	}

	private static boolean hasExtraLabels(List<ExtraCurve> curves) {
		for (ExtraCurve ec : curves) {
			if (!ec.label().isBlank()) {
				return true;
			}
		}
		return false;
	}

	private static void drawShadedRegion(PDPageContentStream stream, String exprA, String exprB,
			double sa, double sb, double xMin, double xMax, double yMin, double yMax,
			float plotLeft, float plotBottom, float plotW, float plotH) throws IOException {
		int shadeSamples = 80;
		List<float[]> upper = new ArrayList<>(shadeSamples + 1);
		List<float[]> lower = new ArrayList<>(shadeSamples + 1);
		for (int i = 0; i <= shadeSamples; i++) {
			double xv = sa + (sb - sa) * i / shadeSamples;
			double ya = evalExpr(exprA, xv);
			double yb = exprB == null ? 0.0 : evalExpr(exprB, xv);
			if (!Double.isFinite(ya) || !Double.isFinite(yb)) {
				continue;
			}
			float px = mapX(xv, xMin, xMax, plotLeft, plotW);
			float pyA = mapY(ya, yMin, yMax, plotBottom, plotH);
			float pyB = mapY(yb, yMin, yMax, plotBottom, plotH);
			upper.add(new float[] { px, pyA });
			lower.add(new float[] { px, pyB });
		}
		if (upper.size() < 2) {
			return;
		}
		stream.saveGraphicsState();
		stream.addRect(plotLeft, plotBottom, plotW, plotH);
		stream.clip();
		stream.setNonStrokingColor(SHADE_FILL);
		stream.moveTo(upper.getFirst()[0], upper.getFirst()[1]);
		for (int i = 1; i < upper.size(); i++) {
			stream.lineTo(upper.get(i)[0], upper.get(i)[1]);
		}
		for (int i = lower.size() - 1; i >= 0; i--) {
			stream.lineTo(lower.get(i)[0], lower.get(i)[1]);
		}
		stream.closePath();
		stream.fill();
		stream.restoreGraphicsState();
	}

	private static void drawGraphCurve(PDPageContentStream stream, String expr,
			double xMin, double xMax, double yMin, double yMax, double ySpan, int samples,
			float plotLeft, float plotBottom, float plotW, float plotH,
			Color color, float lineWidth, boolean dashed) throws IOException {
		stream.setStrokingColor(color);
		stream.setLineWidth(lineWidth);
		stream.setLineDashPattern(dashed ? DASH_PATTERN : NO_DASH, 0f);
		boolean penDown = false;
		double prevY = Double.NaN;
		for (int i = 0; i <= samples; i++) {
			double xv = xMin + (xMax - xMin) * i / samples;
			double yv = evalExpr(expr, xv);
			if (!Double.isFinite(yv) || Math.abs(yv) > Math.max(Math.abs(yMin), Math.abs(yMax)) * 12 + ySpan * 4) {
				if (penDown) {
					stream.stroke();
					penDown = false;
				}
				prevY = Double.NaN;
				continue;
			}
			if (penDown && Double.isFinite(prevY) && Math.abs(yv - prevY) > ySpan * 2.2) {
				stream.stroke();
				penDown = false;
			}
			float px = mapX(xv, xMin, xMax, plotLeft, plotW);
			float py = mapY(yv, yMin, yMax, plotBottom, plotH);
			if (!penDown) {
				stream.moveTo(px, py);
				penDown = true;
			} else {
				stream.lineTo(px, py);
			}
			prevY = yv;
		}
		if (penDown) {
			stream.stroke();
		}
		stream.setLineDashPattern(NO_DASH, 0f);
	}

	private static float drawVariationTable(PDPageContentStream stream, JsonNode fig, float x, float topY,
			float maxWidth, RichTextHelper text) throws IOException {
		JsonNode xVals = fig.get("x_values");
		JsonNode yVals = fig.get("y_values");
		JsonNode marks = fig.get("y_prime_marks");
		JsonNode signs = fig.get("y_prime_signs");
		JsonNode arrows = fig.get("y_arrows");

		int n = xVals.size();
		float tableW = Math.min(maxWidth, 320f);
		float headerColW = 34f;
		float dataW = tableW - headerColW;
		float row1H = 20f;
		float row2H = 20f;
		float row3H = 40f;
		float tableH = row1H + row2H + row3H;

		float tableX = x + (maxWidth - tableW) / 2f;
		float row1Top = topY;
		float row2Top = row1Top - row1H;
		float row3Top = row2Top - row2H;
		float tableBottom = row3Top - row3H;
		float dataX = tableX + headerColW;

		// Header column background
		stream.setNonStrokingColor(HEADER_BG);
		stream.addRect(tableX, tableBottom, headerColW, tableH);
		stream.fill();

		// Outer border & row dividers
		stream.setStrokingColor(AXIS);
		stream.setLineWidth(0.75f);
		stream.addRect(tableX, tableBottom, tableW, tableH);
		stream.stroke();
		line(stream, dataX, tableBottom, dataX, topY);
		line(stream, tableX, row2Top, tableX + tableW, row2Top);
		line(stream, tableX, row3Top, tableX + tableW, row3Top);

		// Row headers
		drawCenteredText(text, "x", tableX, headerColW, row2Top + (row1H - 6.5f) / 2f, 8.8f, LABEL, true, true);
		drawCenteredText(text, "y'", tableX, headerColW, row3Top + (row2H - 6.5f) / 2f, 8.8f, LABEL, true, true);
		drawCenteredText(text, "y", tableX, headerColW, tableBottom + (row3H - 6.5f) / 2f, 8.8f, LABEL, true, true);

		// Column positions for x values
		float innerPad = 18f;
		float spanW = Math.max(20f, dataW - 2 * innerPad);
		float[] colX = new float[n];
		for (int i = 0; i < n; i++) {
			colX[i] = n == 1 ? (dataX + dataW / 2f) : (dataX + innerPad + spanW * i / (n - 1));
			String xv = AIResponseValidator.sanitizeDisplayText(safeText(xVals.get(i)));
			float w = text.width(xv, 8.2f);
			text.draw(xv, colX[i] - w / 2f, row2Top + (row1H - 6.5f) / 2f, 8.2f, LABEL, false, false);
		}

		// Marks at internal points
		for (int i = 1; i < n - 1; i++) {
			String mark = (marks != null && marks.isArray() && i - 1 < marks.size())
					? safeText(marks.get(i - 1))
					: "";
			if ("||".equals(mark)) {
				stream.setStrokingColor(AXIS);
				stream.setLineWidth(0.7f);
				line(stream, colX[i] - 1.4f, tableBottom, colX[i] - 1.4f, row2Top);
				line(stream, colX[i] + 1.4f, tableBottom, colX[i] + 1.4f, row2Top);
			} else if (!mark.isBlank()) {
				String cleanMark = AIResponseValidator.sanitizeDisplayText(mark);
				float mw = text.width(cleanMark, 8.0f);
				text.draw(cleanMark, colX[i] - mw / 2f, row3Top + (row2H - 6.2f) / 2f, 8.0f, LABEL, false, false);
			}
		}

		// Interval signs and arrows
		int intervals = n - 1;
		for (int i = 0; i < intervals; i++) {
			float midX = (colX[i] + colX[i + 1]) / 2f;
			String sign = (signs != null && signs.isArray() && i < signs.size()) ? safeText(signs.get(i)) : "";
			String arrow = (arrows != null && arrows.isArray() && i < arrows.size())
					? safeText(arrows.get(i)).toLowerCase(Locale.ROOT)
					: "";
			String cleanSign = normalizeVariationSign(sign, arrow);
			if (!cleanSign.isBlank()) {
				float sw = text.width(cleanSign, 8.8f);
				text.draw(cleanSign, midX - sw / 2f, row3Top + (row2H - 6.5f) / 2f, 8.8f, LABEL, true, false);
			}
			if ("up".equals(arrow) || "down".equals(arrow)) {
				float leftPad = isDoubleBarAt(marks, i, n) ? 14f : 10f;
				float rightPad = isDoubleBarAt(marks, i + 1, n) ? 14f : 10f;
				float sx = colX[i] + leftPad;
				float ex = colX[i + 1] - rightPad;
				if (ex > sx + 4f) {
					float sy = "up".equals(arrow) ? (tableBottom + 9f) : (row3Top - 9f);
					float ey = "up".equals(arrow) ? (row3Top - 9f) : (tableBottom + 9f);
					stream.setStrokingColor(CURVE);
					stream.setLineWidth(0.95f);
					drawArrow(stream, sx, sy, ex, ey, 4f);
				}
			}
		}

		// Y values at top/bottom based on adjacent arrows
		int yCount = Math.min(n, yVals.size());
		for (int i = 0; i < yCount; i++) {
			String yv = AIResponseValidator.sanitizeDisplayText(safeText(yVals.get(i)));
			if (yv.isBlank()) {
				continue;
			}
			String prev = (arrows != null && arrows.isArray() && i > 0 && i - 1 < arrows.size())
					? safeText(arrows.get(i - 1)).toLowerCase(Locale.ROOT)
					: "";
			String next = (arrows != null && arrows.isArray() && i < arrows.size())
					? safeText(arrows.get(i)).toLowerCase(Locale.ROOT)
					: "";
			boolean isDoubleBar = isDoubleBarAt(marks, i, n);
			if (isDoubleBar) {
				if (yv.contains("|")) {
					String[] parts = yv.split("\\|", 2);
					String leftVal = parts[0].trim();
					String rightVal = parts[1].trim();
					if (!leftVal.isBlank()) {
						float lw = text.width(leftVal, 7.6f);
						float ly = "up".equals(prev) ? (row3Top - 10.5f) : (tableBottom + 4.5f);
						text.draw(leftVal, colX[i] - 4.5f - lw, ly, 7.6f, LABEL, false, false);
					}
					if (!rightVal.isBlank()) {
						float ry = "down".equals(next) ? (row3Top - 10.5f) : (tableBottom + 4.5f);
						text.draw(rightVal, colX[i] + 4.5f, ry, 7.6f, LABEL, false, false);
					}
				} else {
					boolean isTop = "up".equals(prev) || "down".equals(next);
					float yPos = isTop ? (row3Top - 10.5f) : (tableBottom + 4.5f);
					float yw = text.width(yv, 7.6f);
					boolean placeLeft = !prev.isBlank() && next.isBlank();
					float drawX = placeLeft ? (colX[i] - 4.5f - yw) : (colX[i] + 4.5f);
					text.draw(yv, drawX, yPos, 7.6f, LABEL, false, false);
				}
				continue;
			}
			boolean isTop = "up".equals(prev) || "down".equals(next);
			float yPos = isTop ? (row3Top - 10.5f) : (tableBottom + 4.5f);
			float yw = text.width(yv, 8.0f);
			text.draw(yv, colX[i] - yw / 2f, yPos, 8.0f, LABEL, false, false);
		}

		return tableBottom - 4f;
	}

	private static boolean isDoubleBarAt(JsonNode marks, int colIndex, int totalCols) {
		return colIndex > 0 && colIndex < totalCols - 1
				&& marks != null && marks.isArray()
				&& colIndex - 1 < marks.size()
				&& "||".equals(safeText(marks.get(colIndex - 1)));
	}

	private static String normalizeVariationSign(String rawSign, String arrow) {
		String s = rawSign == null ? "" : rawSign.trim().replace('−', '-').replace('–', '-');
		if ("+".equals(s) || "-".equals(s)) {
			return s;
		}
		String a = arrow == null ? "" : arrow.trim().toLowerCase(Locale.ROOT);
		if ("up".equals(a) || a.contains("↗")) {
			return "+";
		}
		if ("down".equals(a) || a.contains("↘")) {
			return "-";
		}
		return "";
	}

	private static float drawGeometry(PDPageContentStream stream, JsonNode fig, float x, float topY,
			float maxWidth, RichTextHelper text) throws IOException {
		float boxW = Math.min(maxWidth, 235f);
		float boxH = 132f;
		float boxX = x + (maxWidth - boxW) / 2f;
		float boxBottom = topY - boxH;
		float pad = 18f;

		stream.setNonStrokingColor(Color.WHITE);
		stream.addRect(boxX, boxBottom, boxW, boxH);
		stream.fill();
		stream.setStrokingColor(BORDER);
		stream.setLineWidth(0.55f);
		stream.addRect(boxX, boxBottom, boxW, boxH);
		stream.stroke();

		JsonNode vertsNode = fig.has("vertices") ? fig.get("vertices") : fig.get("points");
		Map<String, double[]> rawVerts = new HashMap<>();
		double minX = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY;
		double minY = Double.POSITIVE_INFINITY;
		double maxY = Double.NEGATIVE_INFINITY;

		for (JsonNode v : vertsNode) {
			String id = safeText(v.get("id"));
			if (id.isBlank() || !v.has("x") || !v.has("y")) {
				continue;
			}
			double vx = v.get("x").asDouble();
			double vy = v.get("y").asDouble();
			String label = v.has("label") && !v.get("label").isNull() ? safeText(v.get("label")) : id;
			rawVerts.put(id, new double[] { vx, vy, label.hashCode() });
			minX = Math.min(minX, vx);
			maxX = Math.max(maxX, vx);
			minY = Math.min(minY, vy);
			maxY = Math.max(maxY, vy);
		}

		JsonNode circles = fig.get("circles");
		if (circles != null && circles.isArray()) {
			for (JsonNode c : circles) {
				if (c.has("cx") && c.has("cy") && c.has("r")) {
					double cx = c.get("cx").asDouble();
					double cy = c.get("cy").asDouble();
					double r = Math.abs(c.get("r").asDouble());
					minX = Math.min(minX, cx - r);
					maxX = Math.max(maxX, cx + r);
					minY = Math.min(minY, cy - r);
					maxY = Math.max(maxY, cy + r);
				}
			}
		}

		if (rawVerts.isEmpty() || !Double.isFinite(minX)) {
			return boxBottom - 4f;
		}
		double spanX = Math.max(1e-3, maxX - minX);
		double spanY = Math.max(1e-3, maxY - minY);
		double scale = Math.min((boxW - 2 * pad) / spanX, (boxH - 2 * pad) / spanY);
		float offsetX = (float) (boxX + (boxW - spanX * scale) / 2.0);
		float offsetTopY = (float) (topY - (boxH - spanY * scale) / 2.0);

		Map<String, float[]> mapped = new HashMap<>();
		for (Map.Entry<String, double[]> entry : rawVerts.entrySet()) {
			float px = (float) (offsetX + (entry.getValue()[0] - minX) * scale);
			float py = (float) (offsetTopY - (entry.getValue()[1] - minY) * scale);
			mapped.put(entry.getKey(), new float[] { px, py });
		}

		// Circles
		if (circles != null && circles.isArray()) {
			stream.setStrokingColor(GEOM_STROKE);
			stream.setLineWidth(0.85f);
			for (JsonNode c : circles) {
				if (!c.has("cx") || !c.has("cy") || !c.has("r")) {
					continue;
				}
				double cx = c.get("cx").asDouble();
				double cy = c.get("cy").asDouble();
				double r = Math.abs(c.get("r").asDouble());
				boolean dashed = c.path("dashed").asBoolean(false);
				stream.setLineDashPattern(dashed ? DASH_PATTERN : NO_DASH, 0f);
				int segs = 48;
				for (int i = 0; i <= segs; i++) {
					double angle = 2.0 * Math.PI * i / segs;
					float px = (float) (offsetX + (cx + r * Math.cos(angle) - minX) * scale);
					float py = (float) (offsetTopY - (cy + r * Math.sin(angle) - minY) * scale);
					if (i == 0) {
						stream.moveTo(px, py);
					} else {
						stream.lineTo(px, py);
					}
				}
				stream.stroke();
			}
			stream.setLineDashPattern(NO_DASH, 0f);
		}

		// Right-angle markers
		JsonNode rightAngles = fig.get("right_angles");
		if (rightAngles != null && rightAngles.isArray()) {
			stream.setStrokingColor(AXIS);
			stream.setLineWidth(0.65f);
			for (JsonNode ra : rightAngles) {
				float[] v = mapped.get(safeText(ra.get("vertex")));
				float[] p1 = mapped.get(safeText(ra.get("p1")));
				float[] p2 = mapped.get(safeText(ra.get("p2")));
				if (v == null || p1 == null || p2 == null) {
					continue;
				}
				float[] u1 = unitVec(v, p1);
				float[] u2 = unitVec(v, p2);
				float s = 7f;
				float ax = v[0] + u1[0] * s;
				float ay = v[1] + u1[1] * s;
				float cx = ax + u2[0] * s;
				float cy = ay + u2[1] * s;
				float bx = v[0] + u2[0] * s;
				float by = v[1] + u2[1] * s;
				stream.moveTo(ax, ay);
				stream.lineTo(cx, cy);
				stream.lineTo(bx, by);
				stream.stroke();
			}
		}

		// Segments
		JsonNode segments = fig.get("segments");
		if (segments != null && segments.isArray()) {
			stream.setStrokingColor(GEOM_STROKE);
			stream.setLineWidth(1.0f);
			for (JsonNode seg : segments) {
				float[] a = mapped.get(safeText(seg.get("from")));
				float[] b = mapped.get(safeText(seg.get("to")));
				if (a == null || b == null) {
					continue;
				}
				boolean dashed = seg.path("dashed").asBoolean(false);
				stream.setLineDashPattern(dashed ? DASH_PATTERN : NO_DASH, 0f);
				line(stream, a[0], a[1], b[0], b[1]);
			}
			stream.setLineDashPattern(NO_DASH, 0f);
		}

		// Vertices and labels
		float sumX = 0f;
		float sumY = 0f;
		for (float[] pt : mapped.values()) {
			sumX += pt[0];
			sumY += pt[1];
		}
		float centerX = sumX / mapped.size();
		float centerY = sumY / mapped.size();
		for (JsonNode v : vertsNode) {
			String id = safeText(v.get("id"));
			float[] pt = mapped.get(id);
			if (pt == null) {
				continue;
			}
			fillCircle(stream, pt[0], pt[1], 1.8f, POINT);
			String label = v.has("label") && !v.get("label").isNull() ? safeText(v.get("label")) : id;
			if (!label.isBlank()) {
				String clean = AIResponseValidator.sanitizeDisplayText(label);
				float dx = pt[0] - centerX;
				float dy = pt[1] - centerY;
				double dist = Math.hypot(dx, dy);
				float lx = pt[0] + (dist > 1e-3 ? (float) (dx / dist * 8.5) : 4f) - text.width(clean, 8.0f) / 2f;
				float ly = pt[1] + (dist > 1e-3 ? (float) (dy / dist * 8.5) : 5f) - 2.8f;
				text.draw(clean, lx, ly, 8.0f, LABEL, true, false);
			}
		}

		return boxBottom - 4f;
	}

	private static void drawCenteredText(RichTextHelper text, String value, float x, float w, float y,
			float size, Color color, boolean bold, boolean italic) throws IOException {
		float tw = text.width(value, size);
		text.draw(value, x + (w - tw) / 2f, y, size, color, bold, italic);
	}

	private static void line(PDPageContentStream stream, float x1, float y1, float x2, float y2) throws IOException {
		stream.moveTo(x1, y1);
		stream.lineTo(x2, y2);
		stream.stroke();
	}

	private static void drawArrow(PDPageContentStream stream, float x1, float y1, float x2, float y2, float head)
			throws IOException {
		line(stream, x1, y1, x2, y2);
		double angle = Math.atan2(y2 - y1, x2 - x1);
		float leftX = (float) (x2 - head * Math.cos(angle - Math.PI / 6));
		float leftY = (float) (y2 - head * Math.sin(angle - Math.PI / 6));
		float rightX = (float) (x2 - head * Math.cos(angle + Math.PI / 6));
		float rightY = (float) (y2 - head * Math.sin(angle + Math.PI / 6));
		line(stream, x2, y2, leftX, leftY);
		line(stream, x2, y2, rightX, rightY);
	}

	private static void fillCircle(PDPageContentStream stream, float cx, float cy, float r, Color color)
			throws IOException {
		float k = 0.55228475f * r;
		stream.setNonStrokingColor(color);
		stream.moveTo(cx + r, cy);
		stream.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r);
		stream.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy);
		stream.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r);
		stream.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy);
		stream.fill();
	}

	private static float[] unitVec(float[] from, float[] to) {
		double dx = to[0] - from[0];
		double dy = to[1] - from[1];
		double len = Math.hypot(dx, dy);
		if (len < 1e-4) {
			return new float[] { 0f, 0f };
		}
		return new float[] { (float) (dx / len), (float) (dy / len) };
	}

	private static float mapX(double x, double xMin, double xMax, float left, float width) {
		return (float) (left + (x - xMin) / (xMax - xMin) * width);
	}

	private static float mapY(double y, double yMin, double yMax, float bottom, float height) {
		return (float) (bottom + (y - yMin) / (yMax - yMin) * height);
	}

	private static double readNumber(JsonNode node, double fallback) {
		return node != null && node.isNumber() ? node.asDouble() : fallback;
	}

	private static String safeText(JsonNode node) {
		return node != null && !node.isNull() ? node.asText("").trim() : "";
	}

	/**
	 * Lightweight recursive-descent evaluator for simple single-variable
	 * expressions f(x).
	 */
	static double evalExpr(String raw, double xVal) {
		if (raw == null || raw.isBlank()) {
			return Double.NaN;
		}
		String expr = raw.replace("−", "-").replace("×", "*").replace("·", "*").replace("²", "^2").replace("³", "^3");
		int eqIdx = expr.indexOf('=');
		if (eqIdx >= 0) {
			expr = expr.substring(eqIdx + 1);
		}
		Parser parser = new Parser(expr, xVal);
		double value = parser.parseExpression();
		parser.skipSpaces();
		return parser.pos == parser.src.length() ? value : Double.NaN;
	}

	private static final class Parser {
		final String src;
		final double x;
		int pos;

		Parser(String src, double x) {
			this.src = src;
			this.x = x;
		}

		void skipSpaces() {
			while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
				pos++;
			}
		}

		double parseExpression() {
			double v = parseTerm();
			while (true) {
				skipSpaces();
				if (pos < src.length() && src.charAt(pos) == '+') {
					pos++;
					v += parseTerm();
				} else if (pos < src.length() && src.charAt(pos) == '-') {
					pos++;
					v -= parseTerm();
				} else {
					return v;
				}
			}
		}

		double parseTerm() {
			double v = parseUnary();
			while (true) {
				skipSpaces();
				if (pos >= src.length()) {
					return v;
				}
				char c = src.charAt(pos);
				if (c == '*') {
					pos++;
					v *= parseUnary();
				} else if (c == '/') {
					pos++;
					double denom = parseUnary();
					v = denom == 0.0 ? Double.NaN : v / denom;
				} else if (c == '(' || c == 'x' || c == 'X' || Character.isLetter(c)) {
					v *= parseUnary();
				} else {
					return v;
				}
			}
		}

		double parseUnary() {
			skipSpaces();
			if (pos < src.length() && src.charAt(pos) == '+') {
				pos++;
				return parseUnary();
			}
			if (pos < src.length() && src.charAt(pos) == '-') {
				pos++;
				return -parseUnary();
			}
			return parsePower();
		}

		double parsePower() {
			double base = parsePrimary();
			skipSpaces();
			if (pos < src.length() && src.charAt(pos) == '^') {
				pos++;
				double exp = parseUnary();
				return Math.pow(base, exp);
			}
			return base;
		}

		double parsePrimary() {
			skipSpaces();
			if (pos >= src.length()) {
				return Double.NaN;
			}
			char c = src.charAt(pos);
			if (c == '(') {
				pos++;
				double v = parseExpression();
				skipSpaces();
				if (pos < src.length() && src.charAt(pos) == ')') {
					pos++;
				}
				return v;
			}
			if (Character.isDigit(c) || c == '.') {
				int start = pos;
				while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) {
					pos++;
				}
				try {
					return Double.parseDouble(src.substring(start, pos));
				} catch (NumberFormatException ignored) {
					return Double.NaN;
				}
			}
			if (Character.isLetter(c)) {
				int start = pos;
				while (pos < src.length() && Character.isLetter(src.charAt(pos))) {
					pos++;
				}
				String name = src.substring(start, pos).toLowerCase(Locale.ROOT);
				if ("x".equals(name)) {
					return x;
				}
				if ("pi".equals(name)) {
					return Math.PI;
				}
				if ("e".equals(name)) {
					return Math.E;
				}
				skipSpaces();
				double arg;
				if (pos < src.length() && src.charAt(pos) == '(') {
					pos++;
					arg = parseExpression();
					skipSpaces();
					if (pos < src.length() && src.charAt(pos) == ')') {
						pos++;
					}
				} else {
					arg = parseUnary();
				}
				return switch (name) {
					case "sin" -> Math.sin(arg);
					case "cos" -> Math.cos(arg);
					case "tan" -> Math.tan(arg);
					case "abs" -> Math.abs(arg);
					case "sqrt" -> Math.sqrt(arg);
					case "ln" -> Math.log(arg);
					case "log" -> Math.log10(arg);
					case "exp" -> Math.exp(arg);
					default -> Double.NaN;
				};
			}
			return Double.NaN;
		}
	}
}
