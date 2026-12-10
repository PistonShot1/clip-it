import type { MetadataRoute } from "next";
import { siteUrl } from "./_lib/site";

export default function sitemap(): MetadataRoute.Sitemap {
  return ["", "/support", "/privacy", "/terms"].map((p) => ({ url: `${siteUrl}${p}` }));
}
