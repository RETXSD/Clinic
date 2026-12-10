import sys
from pdfminer.high_level import extract_text

def main():
    if len(sys.argv) < 3:
        print("Usage: python extract_pdf_text.py input.pdf output.txt")
        sys.exit(1)
    input_path = sys.argv[1]
    output_path = sys.argv[2]
    text = extract_text(input_path)
    with open(output_path, "w", encoding="utf-8") as f:
        f.write(text)
    print("Extracted to", output_path)

if __name__ == "__main__":
    main()
