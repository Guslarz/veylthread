---
name: add-issue
description: Create a short GitHub issue for a Veylthread bug or proposed change when the user asks to add it to the backlog.
---

Confirm the destination from the GitHub remote or the user's explicit repository. Look for an existing issue before creating a duplicate.

Use a concrete title and a brief body describing the problem or desired outcome. Include reproduction steps for a bug when they are available. Keep just enough context to identify the work. Save the specification and acceptance criteria for when work starts.

Use the user's request to determine whether to create the issue or provide a draft. When creating it with the GitHub CLI, use a body file. Return the resulting issue URL. If the repository or access is unavailable, return the ready-to-post draft and describe the blocker.
