import {
    BatchDeleteFilesRequest,
    BatchDeleteFilesResponse,
    DeleteFileRequest,
    DeleteFileResponse,
    FileMetaAPI,
    GetFileRequest,
    GetFileResponse,
    ListUploadedFilesRequest,
    ImageFileScope,
    ListUploadedFilesResponse,
} from '@/app/api/zpotify';
import { BaseService } from '@/shared/api/BaseService.ts';

export interface FileHashResult {
    fileId: string;
    songId?: string;
}

export type ImageScope = 'all' | 'pending' | 'installed';

export interface ImageSearchRequest {
    query: string;
    scope: ImageScope;
    limit: number;
    offset: number;
}

const IMAGE_SCOPES: Record<ImageScope, ImageFileScope> = {
    all: ImageFileScope.IMAGE_FILE_SCOPE_UNSPECIFIED,
    pending: ImageFileScope.PENDING,
    installed: ImageFileScope.INSTALLED,
};

export interface ImageFileItem {
    id: string;
    path: string;
    isPending: boolean;
}

export interface ImageFilePage {
    files: ImageFileItem[];
    total: number;
}

export interface IFileService {
    ListUploadedFiles(req: ListUploadedFilesRequest): Promise<ListUploadedFilesResponse>;
    GetFile(req: GetFileRequest): Promise<GetFileResponse>;
    checkByHashes(hashes: string[]): Promise<Map<string, FileHashResult>>;
    checkSongsByFileIds(fileIds: string[]): Promise<Map<string, string>>;
    DeleteFile(req: DeleteFileRequest): Promise<DeleteFileResponse>;
    BatchDeleteFiles(req: BatchDeleteFilesRequest): Promise<BatchDeleteFilesResponse>;
    searchImageFiles(req: ImageSearchRequest): Promise<ImageFilePage>;
}

export class FileService extends BaseService implements IFileService {
    async ListUploadedFiles(req: ListUploadedFilesRequest): Promise<ListUploadedFilesResponse> {
        return this.executeAuthApiCall(async (initReq) => {
            return FileMetaAPI.ListUploadedFiles(req, initReq);
        });
    }

    async GetFile(req: GetFileRequest): Promise<GetFileResponse> {
        return this.executeAuthApiCall(async (initReq) => {
            return FileMetaAPI.GetFile(req, initReq);
        });
    }

    async DeleteFile(req: DeleteFileRequest): Promise<DeleteFileResponse> {
        return this.executeAuthApiCall(async (initReq) => {
            return FileMetaAPI.DeleteFile(req, initReq);
        });
    }

    async BatchDeleteFiles(req: BatchDeleteFilesRequest): Promise<BatchDeleteFilesResponse> {
        return this.executeAuthApiCall(async (initReq) => {
            return FileMetaAPI.BatchDeleteFiles(req, initReq);
        });
    }

    async searchImageFiles(req: ImageSearchRequest): Promise<ImageFilePage> {
        return this.executeAuthApiCall(async (initReq) => {
            const resp = await FileMetaAPI.SearchImageFiles({ ...req, scope: IMAGE_SCOPES[req.scope] }, initReq);
            const files: ImageFileItem[] = [];
            (resp.files ?? []).forEach((f) => {
                if (f.id && f.path) files.push({ id: f.id, path: f.path, isPending: f.isPending === true });
            });
            return { files, total: resp.total ?? 0 };
        });
    }

    async checkByHashes(hashes: string[]): Promise<Map<string, FileHashResult>> {
        return this.executeAuthApiCall(async (initReq) => {
            const resp = await FileMetaAPI.CheckFilesByHashes({ hashes }, initReq);
            const map = new Map<string, FileHashResult>();
            (resp.found ?? []).forEach((f) => {
                if (f.hash && f.fileId) map.set(f.hash, { fileId: f.fileId, songId: f.songId });
            });
            return map;
        });
    }

    async checkSongsByFileIds(fileIds: string[]): Promise<Map<string, string>> {
        return this.executeAuthApiCall(async (initReq) => {
            const resp = await FileMetaAPI.CheckSongsByFileIds({ fileIds }, initReq);
            const map = new Map<string, string>();
            (resp.found ?? []).forEach((f) => {
                if (f.fileId && f.songId) map.set(f.fileId, f.songId);
            });
            return map;
        });
    }
}

export const fileService = new FileService();
