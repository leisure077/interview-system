"use client";

import { AiPlugin } from "@/ai-plugins/types";
import { AiScene } from "@/stores/aiHost";

class PluginRegistryImpl {
  private plugins: AiPlugin[] = [];

  register(plugin: AiPlugin) {
    const idx = this.plugins.findIndex((p) => p.scene === plugin.scene);
    if (idx >= 0) {
      this.plugins[idx] = plugin;
    } else {
      this.plugins.push(plugin);
    }
  }

  match(pathname: string): AiPlugin | null {
    for (const plugin of this.plugins) {
      if (plugin.matches(pathname)) {
        return plugin;
      }
    }
    const generic = this.plugins.find((p) => p.scene === "generic");
    return generic ?? null;
  }

  getByScene(scene: AiScene): AiPlugin | null {
    return this.plugins.find((p) => p.scene === scene) ?? null;
  }

  size() {
    return this.plugins.length;
  }

  clear() {
    this.plugins = [];
  }
}

export const pluginRegistry = new PluginRegistryImpl();
