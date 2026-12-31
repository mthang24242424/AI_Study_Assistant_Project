export interface GraphPoint {
  x: number;
  y: number;
  label?: string | null;
}

export interface GraphExtraCurve {
  expression: string;
  label?: string | null;
  dashed?: boolean | null;
}

export interface FunctionGraphFigure {
  type: "function_graph";
  caption?: string | null;
  expression: string;
  extra_expressions?: Array<GraphExtraCurve | string> | null;
  shade_x_range?: number[] | null;
  x_min?: number | null;
  x_max?: number | null;
  y_min?: number | null;
  y_max?: number | null;
  asymptotes_x?: number[] | null;
  asymptotes_y?: number[] | null;
  graph_points?: GraphPoint[] | null;
}

export interface VariationTableFigure {
  type: "variation_table";
  caption?: string | null;
  x_values: string[];
  y_prime_marks?: string[] | null;
  y_prime_signs?: string[] | null;
  y_values: string[];
  y_arrows?: string[] | null;
}

export interface GeometryVertex {
  id: string;
  x: number;
  y: number;
  label?: string | null;
  label_dx?: number | null;
  label_dy?: number | null;
}

export interface GeometrySegment {
  from: string;
  to: string;
  dashed?: boolean | null;
}

export interface GeometryCircle {
  cx: number;
  cy: number;
  r: number;
  dashed?: boolean | null;
}

export interface GeometryRightAngle {
  vertex: string;
  p1: string;
  p2: string;
}

export interface GeometryFigure {
  type: "geometry";
  caption?: string | null;
  vertices: GeometryVertex[];
  segments?: GeometrySegment[] | null;
  circles?: GeometryCircle[] | null;
  right_angles?: GeometryRightAngle[] | null;
}

export type QuestionFigure = FunctionGraphFigure | VariationTableFigure | GeometryFigure;
