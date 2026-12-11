package com.example.ocr.service;

import com.example.ocr.dto.response.CinAutoResponse;

public interface CinAutoService {

    CinAutoResponse lire(byte[] contenu);
}