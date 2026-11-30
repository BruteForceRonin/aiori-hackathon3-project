Adapter B

## Limits

- The planned `ask_b` tool may call Gemini again and append another `B_ANSWERED`
  event if a caller replays the same question ID. Adapter A should skip automatic
  retries for questions.
