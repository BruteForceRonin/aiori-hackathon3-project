from time import perf_counter

from dotenv import load_dotenv
import os
from google import genai

load_dotenv()
gemini_model = os.environ["GEMINI_MODEL"]

client = genai.Client()
prompt = (
    "Write a one-sentence confirmation for this completed mock order: "
    "3 washers. Include the item and quantity. Use plain text and keep it "
    "under 200 characters."
)

started_at = perf_counter() #perf_counter is pythons stopwatch
response = client.models.generate_content(
    model=gemini_model,
    contents=prompt,
)
elapsed = perf_counter() - started_at #to find the elapsed time, subtract the start time from the current time

print(response.text)
print(f"Gemini call took {elapsed:.2f} seconds")