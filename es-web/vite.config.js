import { defineConfig, loadEnv } from "vite";

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "EXAM_");
  const target =
    process.env.EXAM_API_TARGET ||
    env.EXAM_API_TARGET ||
    "http://127.0.0.1:8080";
  const proxy = { "/api": target };
  return {
    server: { proxy },
    preview: { proxy },
  };
});
