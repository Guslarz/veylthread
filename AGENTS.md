# Working on Veylthread

- Work in a separate worktree on a separate branch. Changes directly on `master` require an explicit user request.
- In a local layout with a `.bare` clone, create worktrees alongside `.bare`. Verify the path and branch before editing. In Herdr, follow the worktree switching procedure for the current session.
- Obtain separate, explicit user approval before creating or changing any commit, including with `--amend`. Omit references to AI agents and trailers crediting them in commit messages.
- A GitHub issue records a problem or desired outcome. Write the relevant specification and acceptance criteria when work begins. See [CONTRIBUTING.md](CONTRIBUTING.md) for the process.
- When changing the client or server, check the contract in [docs/spec/protocol-v1.md](docs/spec/protocol-v1.md).
