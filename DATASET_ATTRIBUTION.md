# Dataset attribution and license

## Goodreads Books

- Dataset: [Goodreads-books](https://www.kaggle.com/datasets/jealousleopard/goodreadsbooks)
- Kaggle owner/reference: `jealousleopard` (creator name shown as Soumik)
- Kaggle listing license: **CC0: Public Domain**
- Local input file: [`dataset/books.csv`](dataset/books.csv)

The Kaggle dataset page describes the records as having been collected through the Goodreads API and asks users to review the [Goodreads API terms](https://www.goodreads.com/api/terms). This project includes the CSV under the license displayed by Kaggle and does not claim endorsement by Goodreads or Kaggle. Users remain responsible for assessing the source terms that apply to their own use.

## How the application uses the CSV

The file contains book catalogue metadata, including source book ID, title, authors, rating, ISBN and ISBN-13, language, page count, review counts, publication date, and publisher. The importer stores the catalogue fields used by the application, preserves ISBN identifiers as text, maps optional blanks to SQL `NULL`, skips malformed or invalid rows, and uses database uniqueness rules to avoid duplicate imports.

The dataset does not provide this application's library members, loans, returns, fines, or payments. Imported entries start with one total copy and one available copy as an application default; that value is not a verified physical inventory count.
