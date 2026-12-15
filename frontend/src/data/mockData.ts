import { BookOpen, FileText, GraduationCap, Sparkles } from "lucide-react";

export const subjects = [
  { id: "javascript", name: "JavaScript Essentials", code: "CS101", color: "primary", icon: BookOpen, documents: 8, quizzes: 6, progress: 72, lastStudied: "Today", description: "Core JavaScript concepts, DOM, and modern patterns." },
  { id: "data-structures", name: "Data Structures & Algorithms", code: "CS204", color: "info", icon: GraduationCap, documents: 12, quizzes: 9, progress: 54, lastStudied: "Yesterday", description: "Foundational structures, algorithms, and problem solving." },
  { id: "python", name: "Intro to Python", code: "CS110", color: "success", icon: Sparkles, documents: 5, quizzes: 4, progress: 88, lastStudied: "Mon, May 19", description: "Python syntax, control flow, functions, and data handling." },
  { id: "database", name: "Database Systems", code: "CS230", color: "warning", icon: FileText, documents: 7, quizzes: 5, progress: 36, lastStudied: "May 16", description: "Relational data, SQL, normalization, and transactions." },
];
export const documents = [
  { id: "doc-1", name: "JavaScript Fundamentals.pdf", subject: "JavaScript Essentials", type: "PDF", size: "4.8 MB", pages: 42, added: "May 20, 2025", color: "primary" },
  { id: "doc-2", name: "DOM Events & Browser APIs.txt", subject: "JavaScript Essentials", type: "TXT", size: "128 KB", pages: 1, added: "May 18, 2025", color: "info" },
  { id: "doc-3", name: "Sorting Algorithms.pdf", subject: "Data Structures & Algorithms", type: "PDF", size: "3.2 MB", pages: 31, added: "May 17, 2025", color: "warning" },
  { id: "doc-4", name: "Python Quick Reference.pdf", subject: "Intro to Python", type: "PDF", size: "2.1 MB", pages: 18, added: "May 14, 2025", color: "success" },
];
export const quizzes = [
  { id: "js-basics", title: "JavaScript: Core Concepts", subject: "JavaScript Essentials", questions: 15, difficulty: "Medium", score: "86%", updated: "May 20, 2025", color: "primary", icon: BookOpen },
  { id: "sorting", title: "Sorting Algorithms", subject: "Data Structures & Algorithms", questions: 10, difficulty: "Hard", score: "72%", updated: "May 18, 2025", color: "warning", icon: GraduationCap },
  { id: "python-functions", title: "Functions & Modules", subject: "Intro to Python", questions: 10, difficulty: "Easy", score: "94%", updated: "May 16, 2025", color: "success", icon: Sparkles },
  { id: "sql", title: "SQL Fundamentals", subject: "Database Systems", questions: 15, difficulty: "Medium", score: "—", updated: "May 15, 2025", color: "info", icon: FileText },
];
export const questions = [
  { prompt: "Which method creates a new array containing only elements that pass a test?", options: ["map()", "filter()", "reduce()", "forEach()"], answer: 1 },
  { prompt: "What does the strict equality operator (===) compare?", options: ["Only the value", "Only the type", "Value and type", "The variable name"], answer: 2 },
  { prompt: "Which keyword declares a block-scoped variable that can be reassigned?", options: ["const", "let", "varies", "static"], answer: 1 },
  { prompt: "What is returned by Array.prototype.find() when no item matches?", options: ["null", "false", "An empty array", "undefined"], answer: 3 },
];
export const attempts = [
  { title: "JavaScript: Core Concepts", subject: "JavaScript Essentials", date: "Today, 9:42 AM", score: 86, correct: "13 / 15", duration: "12 min" },
  { title: "Sorting Algorithms", subject: "Data Structures & Algorithms", date: "Yesterday", score: 72, correct: "7 / 10", duration: "16 min" },
  { title: "Functions & Modules", subject: "Intro to Python", date: "May 16, 2025", score: 94, correct: "9 / 10", duration: "8 min" },
];
