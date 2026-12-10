package models;

/**
 * A registered library member.
 */
public record Member(
        String memberId,
        String name,
        String department,
        String email,
        String phone,
        String registrationDate,
        String status) {
}
