import api from './api';
import type { FileUploadResponseDTO } from '../types/dto';

const API_URL = '/files';

export const uploadFile = async (file: File, type = 'general'): Promise<FileUploadResponseDTO> => {
    const formData = new FormData();
    formData.append('file', file);
    formData.append('type', type);

    const response = await api.post<FileUploadResponseDTO>(`${API_URL}/upload`, formData, {
        headers: {
            'Content-Type': 'multipart/form-data',
        },
    });

    return response.data;
};

export const downloadFile = async (
    fileName: string,
    type = 'general',
    signal?: AbortSignal
): Promise<Blob> => {
    const baseName = fileName.split('/').pop() || fileName;
    const response = await api.get<Blob>(
        `${API_URL}/download/${encodeURIComponent(type)}/${encodeURIComponent(baseName)}`,
        { responseType: 'blob', signal }
    );
    return response.data;
};

const fileUploadService = {
    uploadFile,
    downloadFile,
};

export default fileUploadService;
