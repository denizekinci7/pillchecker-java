# PillChecker

> Archived: this project is no longer maintained.
> **For learning only. Not medical advice.** It can miss serious interactions, and "no match" does not mean a combination is safe. Ask a pharmacist or doctor.
> ![PillChecker showing a warfarin and ibuprofen check](docs/screenshot.png)

A Java desktop and command-line app that looks for drug interaction warnings in US drug labels.

> **Not medical advice.** This is a learning project. It can miss serious interactions, and "no match" does not mean a combination is safe. Ask a pharmacist or doctor.

## Features

- Checks pairs of drugs, or one new drug against a saved list
- Shows the label sentence behind a match
- Resolves brand and salt names with RxNorm
- Flags duplicate ingredients and a few known high-risk pairs
- English, Turkish and Russian interface (partial), light and dark themes

## Run

On macOS or Linux you can also start the app with `./run.sh`.
Requires JDK 21 or newer and an internet connection for new lookups. From the project folder:

```bash
javac -d out pillchecker/Gui.java pillchecker/Main.java pillchecker/*/*.java
cp pillchecker/*.properties pillchecker/*.csv out/pillchecker/
java -cp out pillchecker.Gui
```

Command line:

```bash
java -cp out pillchecker.Main warfarin ibuprofen
```

## Limitations

- Results come from US labels in English. Drugs and brands elsewhere may differ.
- Matching is by drug names and a small set of drug classes.
- Severity is estimated from label sections and a few built-in rules. It is not a clinical rating.
- Doses, age, pregnancy and medical conditions are not considered.
- The local brand list is very small.
- Turkish and Russian translations are partial and have not been reviewed by a specialist. Label quotes are in English.
- There are no Russian brand names yet.
- Built-in high-risk rules cover only a few combinations.

## Privacy

The saved medication list and label cache are stored unencrypted in `~/.pillchecker`. Drug names are sent to openFDA and the US National Library of Medicine for lookups.

## AI assistance

Built with help from an AI assistant (Claude & Gemini), which wrote parts of the code and documentation.

## Data sources

- [openFDA drug labeling](https://open.fda.gov/apis/drug/label/)
- [RxNorm and RxClass](https://lhncbc.nlm.nih.gov/RxNav/) from the US National Library of Medicine

This project is not endorsed by the FDA or the National Library of Medicine, and neither is responsible for its results.
