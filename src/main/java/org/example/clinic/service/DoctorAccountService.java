package org.example.clinic.service;

import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.Specialization;
import org.example.clinic.entity.User;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DoctorAccountService {

    private final UserService userService;
    private final DoctorService doctorService;

    public DoctorAccountService(UserService userService, DoctorService doctorService) {
        this.userService = userService;
        this.doctorService = doctorService;
    }

    @Transactional
    public Doctor createDoctorAccount(String name, String email, String password,
                                      Specialization specialization) {
        User user;
        try {
            user = userService.register(name, email, password, "DOCTOR");
        } catch (IllegalArgumentException | DataIntegrityViolationException exception) {
            throw new DuplicateDoctorAccountException(exception);
        }

        Doctor doctor = Doctor.builder()
                .userId(user.getId())
                .name(name)
                .specialization(specialization)
                .active(true)
                .build();
        return doctorService.save(doctor);
    }
}
