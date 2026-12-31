package vn.studyassistant.aigeneration.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gemini v1beta OpenAPI-subset responseSchema forcing a solve-first token order:
 * question_text -> figure -> working_solution -> correct_option_text -> distractors -> explanation -> source_reference.
 */
public final class QuizResponseSchema {

	private static final Map<String, Object> SOLVE_FIRST_SCHEMA = buildSolveFirstSchema();

	private QuizResponseSchema() {
	}

	public static Map<String, Object> solveFirstSchema() {
		return SOLVE_FIRST_SCHEMA;
	}

	private static Map<String, Object> buildSolveFirstSchema() {
		Map<String, Object> graphPoint = object(
				ordered(
						"x", number(false),
						"y", number(false),
						"label", string(true)),
				List.of("x", "y", "label"),
				List.of("x", "y"),
				false);

		Map<String, Object> extraCurve = object(
				ordered(
						"expression", string(false),
						"label", string(true),
						"dashed", bool(true)),
				List.of("expression", "label", "dashed"),
				List.of("expression"),
				false);

		Map<String, Object> vertex = object(
				ordered(
						"id", string(false),
						"x", number(false),
						"y", number(false),
						"label", string(true),
						"label_dx", number(true),
						"label_dy", number(true)),
				List.of("id", "x", "y", "label", "label_dx", "label_dy"),
				List.of("id", "x", "y"),
				false);

		Map<String, Object> segment = object(
				ordered(
						"from", string(false),
						"to", string(false),
						"dashed", bool(true)),
				List.of("from", "to", "dashed"),
				List.of("from", "to"),
				false);

		Map<String, Object> circle = object(
				ordered(
						"cx", number(false),
						"cy", number(false),
						"r", number(false),
						"dashed", bool(true)),
				List.of("cx", "cy", "r", "dashed"),
				List.of("cx", "cy", "r"),
				false);

		Map<String, Object> rightAngle = object(
				ordered(
						"vertex", string(false),
						"p1", string(false),
						"p2", string(false)),
				List.of("vertex", "p1", "p2"),
				List.of("vertex", "p1", "p2"),
				false);

		Map<String, Object> figureSchema = object(
				ordered(
						"type", stringEnum(List.of("function_graph", "variation_table", "geometry")),
						"caption", string(true),
						"expression", string(true),
						"extra_expressions", nullableArray(extraCurve),
						"shade_x_range", nullableArray(number(false)),
						"x_min", number(true),
						"x_max", number(true),
						"y_min", number(true),
						"y_max", number(true),
						"asymptotes_x", nullableArray(number(false)),
						"asymptotes_y", nullableArray(number(false)),
						"graph_points", nullableArray(graphPoint),
						"x_values", nullableArray(string(false)),
						"y_prime_marks", nullableArray(string(false)),
						"y_prime_signs", nullableArray(string(false)),
						"y_values", nullableArray(string(false)),
						"y_arrows", nullableArray(string(false)),
						"vertices", nullableArray(vertex),
						"segments", nullableArray(segment),
						"circles", nullableArray(circle),
						"right_angles", nullableArray(rightAngle)),
				List.of(
						"type", "caption",
						"expression", "extra_expressions", "shade_x_range", "x_min", "x_max", "y_min", "y_max", "asymptotes_x", "asymptotes_y", "graph_points",
						"x_values", "y_prime_marks", "y_prime_signs", "y_values", "y_arrows",
						"vertices", "segments", "circles", "right_angles"),
				List.of("type"),
				true);

		Map<String, Object> distractorsSchema = new LinkedHashMap<>();
		distractorsSchema.put("type", "ARRAY");
		distractorsSchema.put("items", string(false));
		distractorsSchema.put("minItems", 3);
		distractorsSchema.put("maxItems", 3);

		Map<String, Object> questionSchema = object(
				ordered(
						"question_text", string(false),
						"figure", figureSchema,
						"working_solution", string(false),
						"correct_option_text", string(false),
						"distractors", distractorsSchema,
						"explanation", string(false),
						"source_reference", string(true)),
				List.of(
						"question_text",
						"figure",
						"working_solution",
						"correct_option_text",
						"distractors",
						"explanation",
						"source_reference"),
				List.of(
						"question_text",
						"working_solution",
						"correct_option_text",
						"distractors",
						"explanation"),
				false);

		Map<String, Object> questionsArray = new LinkedHashMap<>();
		questionsArray.put("type", "ARRAY");
		questionsArray.put("items", questionSchema);

		return object(
				ordered("questions", questionsArray),
				List.of("questions"),
				List.of("questions"),
				false);
	}

	private static Map<String, Object> ordered(Object... pairs) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			map.put((String) pairs[i], pairs[i + 1]);
		}
		return map;
	}

	private static Map<String, Object> object(
			Map<String, Object> properties,
			List<String> ordering,
			List<String> required,
			boolean nullable) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "OBJECT");
		schema.put("properties", properties);
		schema.put("propertyOrdering", ordering);
		schema.put("required", required);
		if (nullable) {
			schema.put("nullable", true);
		}
		return schema;
	}

	private static Map<String, Object> string(boolean nullable) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "STRING");
		if (nullable) {
			schema.put("nullable", true);
		}
		return schema;
	}

	private static Map<String, Object> stringEnum(List<String> values) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "STRING");
		schema.put("enum", values);
		return schema;
	}

	private static Map<String, Object> number(boolean nullable) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "NUMBER");
		if (nullable) {
			schema.put("nullable", true);
		}
		return schema;
	}

	private static Map<String, Object> bool(boolean nullable) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "BOOLEAN");
		if (nullable) {
			schema.put("nullable", true);
		}
		return schema;
	}

	private static Map<String, Object> nullableArray(Map<String, Object> itemSchema) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "ARRAY");
		schema.put("items", itemSchema);
		schema.put("nullable", true);
		return schema;
	}
}
