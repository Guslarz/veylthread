---
name: change-from-issue
description: Implement a Veylthread change from a GitHub issue and capture its behavior as a specification when work starts.
---

Read the issue and the current behavior. Follow the repository's worktree rules. Use the issue as the scope and define observable behavior and acceptance criteria in the relevant file under docs/spec/ before implementation. Update an existing specification when it already owns the behavior.

Use docs/spec/protocol-v1.md for changes that affect both client and server. Add or adjust the verification that covers the issue's acceptance criteria. Update the user guide if required user steps change.

In the PR, link the issue and specification and record the checks actually run. Follow AGENTS.md for commit approval.
