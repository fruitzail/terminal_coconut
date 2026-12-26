# After Android closed the app: what the tab said, then a new prompt.
if [ -n "$COCONUT_OLD" ] && [ -r "$COCONUT_OLD" ]; then
  printf '\033[2m'; cat "$COCONUT_OLD"; rm -f "$COCONUT_OLD"; printf '\033[0m\n\033[2;3mRestored. What was running has ended.\033[0m\n'
fi
unset COCONUT_OLD
