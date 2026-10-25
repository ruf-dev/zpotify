/* eslint-disable */
// @ts-nocheck

/**
 * This file is a generated Typescript file for GRPC Gateway, DO NOT MODIFY
 */

import * as fm from "./fetch.pb";
import * as ZpotifyApiZpotifyCommon from "./zpotify_common.pb";


export enum ImageFileScope {
  IMAGE_FILE_SCOPE_UNSPECIFIED = "IMAGE_FILE_SCOPE_UNSPECIFIED",
  PENDING = "PENDING",
  INSTALLED = "INSTALLED",
}

export type ListUploadedFilesRequest = {
  temporaryOnly?: boolean;
};

export type ListUploadedFilesResponse = {
  files?: ZpotifyApiZpotifyCommon.SongFile[];
};

export type ListUploadedFiles = Record<string, never>;

export type GetFileRequest = {
  fileId?: string;
};

export type GetFileResponse = {
  file?: FileInfo;
};

export type GetFile = Record<string, never>;

export type FileInfo = {
  id?: string;
  path?: string;
  sizeBytes?: string;
  durationSec?: string;
};

export type CheckFilesByHashesRequest = {
  hashes?: string[];
};

export type CheckFilesByHashesFoundFileByHash = {
  hash?: string;
  fileId?: string;
  songId?: string;
};

export type CheckFilesByHashesResponse = {
  found?: CheckFilesByHashesFoundFileByHash[];
};

export type CheckFilesByHashes = Record<string, never>;

export type CheckSongsByFileIdsRequest = {
  fileIds?: string[];
};

export type CheckSongsByFileIdsFoundSongByFileId = {
  fileId?: string;
  songId?: string;
};

export type CheckSongsByFileIdsResponse = {
  found?: CheckSongsByFileIdsFoundSongByFileId[];
};

export type CheckSongsByFileIds = Record<string, never>;

export type DeleteFileRequest = {
  fileId?: string;
};

export type DeleteFileResponse = Record<string, never>;

export type DeleteFile = Record<string, never>;

export type BatchDeleteFilesRequest = {
  fileIds?: string[];
};

export type BatchDeleteFilesResponse = Record<string, never>;

export type BatchDeleteFiles = Record<string, never>;

export type ImageFile = {
  id?: string;
  path?: string;
  sizeBytes?: string;
  isPending?: boolean;
};

export type SearchImageFilesRequest = {
  query?: string;
  scope?: ImageFileScope;
  limit?: number;
  offset?: number;
};

export type SearchImageFilesResponse = {
  files?: ImageFile[];
  total?: number;
};

export type SearchImageFiles = Record<string, never>;

export class FileMetaAPI {
  static ListUploadedFiles(this:void, req: ListUploadedFilesRequest, initReq?: fm.InitReq): Promise<ListUploadedFilesResponse> {
    return fm.fetchRequest<ListUploadedFilesResponse>(`/api/file_meta/list`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static GetFile(this:void, req: GetFileRequest, initReq?: fm.InitReq): Promise<GetFileResponse> {
    return fm.fetchRequest<GetFileResponse>(`/api/file_meta/${req.fileId}?${fm.renderURLSearchParams(req, ["fileId"])}`, {...initReq, method: "GET"});
  }
  static CheckFilesByHashes(this:void, req: CheckFilesByHashesRequest, initReq?: fm.InitReq): Promise<CheckFilesByHashesResponse> {
    return fm.fetchRequest<CheckFilesByHashesResponse>(`/api/file_meta/check_hashes`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static CheckSongsByFileIds(this:void, req: CheckSongsByFileIdsRequest, initReq?: fm.InitReq): Promise<CheckSongsByFileIdsResponse> {
    return fm.fetchRequest<CheckSongsByFileIdsResponse>(`/api/file_meta/check_songs_by_ids`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static DeleteFile(this:void, req: DeleteFileRequest, initReq?: fm.InitReq): Promise<DeleteFileResponse> {
    return fm.fetchRequest<DeleteFileResponse>(`/api/file_meta/${req.fileId}?${fm.renderURLSearchParams(req, ["fileId"])}`, {...initReq, method: "DELETE"});
  }
  static BatchDeleteFiles(this:void, req: BatchDeleteFilesRequest, initReq?: fm.InitReq): Promise<BatchDeleteFilesResponse> {
    return fm.fetchRequest<BatchDeleteFilesResponse>(`/api/file_meta/batch_delete`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static SearchImageFiles(this:void, req: SearchImageFilesRequest, initReq?: fm.InitReq): Promise<SearchImageFilesResponse> {
    return fm.fetchRequest<SearchImageFilesResponse>(`/api/file_meta/search_images`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
}