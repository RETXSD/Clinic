package org.example.clinic.service;

import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class DoctorServiceImpl implements DoctorService {

    private final DoctorDao doctorDao;
    private final DoctorScheduleDao scheduleDao;

    public DoctorServiceImpl(DoctorDao doctorDao, DoctorScheduleDao scheduleDao) {
        this.doctorDao = doctorDao;
        this.scheduleDao = scheduleDao;
    }

    @Override
    public Doctor save(Doctor doctor) {
        doctorDao.save(doctor);
        return doctor;
    }

    @Override
    public void update(Doctor doctor) {
        doctorDao.update(doctor);
    }

    @Override
    public void deleteById(Integer id) {
        doctorDao.deleteById(id);
    }

    @Override
    public Optional<Doctor> findById(Integer id) {
        return doctorDao.findById(id);
    }

    @Override
    public Optional<Doctor> findByUserId(Integer userId) {
        return doctorDao.findByUserId(userId);
    }

    @Override
    public List<Doctor> findAll() {
        return doctorDao.findAll();
    }

    @Override
    public List<Doctor> findAllActive() {
        return doctorDao.findAllActive();
    }

    @Override
    public List<Doctor> findBySpecialization(Specialization specialization) {
        return doctorDao.findBySpecialization(specialization);
    }

    @Override
    public void saveSchedule(DoctorSchedule schedule) {
        scheduleDao.save(schedule);
    }

    @Override
    public void deleteSchedule(Integer scheduleId) {
        scheduleDao.deleteById(scheduleId);
    }

    @Override
    public List<DoctorSchedule> findSchedulesByDoctorId(Integer doctorId) {
        return scheduleDao.findByDoctorId(doctorId);
    }
}
