declare module "@semantic-release/commit-analyzer" {
  export function analyzeCommits(
    config: Record<string, unknown>,
    context: object,
  ): Promise<string | null>;
}

declare module "@semantic-release/release-notes-generator" {
  export function generateNotes(
    config: Record<string, unknown>,
    context: object,
  ): Promise<string>;
}
