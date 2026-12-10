package models;

/**
 * One book catalogue entry and its current copy counts.
 */
public record Book(
        int bookId,
        String title,
        String authors,
        String isbn,
        String isbn13,
        String publisher,
        String publicationDate,
        String languageCode,
        Double averageRating,
        Integer numPages,
        int totalCopies,
        int availableCopies) {

    public String availabilityStatus() {
        return availableCopies > 0 ? "Available" : "Out of stock";
    }
}
