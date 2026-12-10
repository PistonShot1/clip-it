import type { Config } from "tailwindcss";

/*
 * Colours are the Clip It / Clipward app's own (desktop-clipit/ui/style.css,
 * and the Compose colour scheme in android-clipit MainActivity.kt):
 * warm off-white paper, indigo accent #534AB7 (#8F87E6 in dark), teal for
 * "connected". The site follows the OS light/dark setting, like the app.
 */
const config: Config = {
  darkMode: "media",
  content: ["./app/**/*.{js,ts,jsx,tsx,mdx}"],
  theme: {
    extend: {
      colors: {
        brand: {
          DEFAULT: "#534AB7",
          50: "#EEEDFB",
          100: "#DEDBF7",
          200: "#BDB8EF",
          300: "#ACA6E9",
          400: "#8F87E6",
          500: "#6B62CF",
          600: "#534AB7",
          700: "#433B96",
          800: "#2F2A6B",
          900: "#15122E",
        },
        paper: { DEFAULT: "#F7F7F5", dark: "#1B1B1A" },
        card: { DEFAULT: "#FFFFFF", dark: "#262624" },
        ink: { DEFAULT: "#1F1F1D", dark: "#ECEBE6" },
        mute: { DEFAULT: "#6B6A66", dark: "#A09F99" },
        line: { DEFAULT: "#E3E1DA", dark: "#3A3A37" },
        ok: { DEFAULT: "#0F6E56", dark: "#5DCAA5" },
        warn: { DEFAULT: "#854F0B", dark: "#EF9F27" },
      },
      fontFamily: {
        sans: ["-apple-system", "BlinkMacSystemFont", '"Segoe UI"', "Roboto", "ui-sans-serif", "system-ui", "sans-serif"],
        mono: ["ui-monospace", "SFMono-Regular", "Menlo", "Consolas", "monospace"],
      },
    },
  },
  plugins: [],
};

export default config;
