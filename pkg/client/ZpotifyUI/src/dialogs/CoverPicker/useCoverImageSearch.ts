import { useMemo } from 'react';
import { useInfiniteQuery } from '@tanstack/react-query';
import type { InfiniteData } from '@tanstack/react-query';

import { fileService } from '@/shared/api/FileService.ts';
import type { ImageFileItem, ImageFilePage, ImageScope } from '@/shared/api/FileService.ts';

const PAGE_SIZE = 40;

export function useCoverImageSearch(query: string, scope: ImageScope) {
    const search = useInfiniteQuery<ImageFilePage, Error, InfiniteData<ImageFilePage, number>, unknown[], number>({
        queryKey: ['coverImageSearch', query, scope],
        initialPageParam: 0,
        queryFn: ({ pageParam }) => fileService.searchImageFiles({ query, scope, limit: PAGE_SIZE, offset: pageParam }),
        getNextPageParam: (lastPage, allPages) => {
            const loaded = allPages.reduce((sum, page) => sum + page.files.length, 0);
            return loaded < lastPage.total && lastPage.files.length > 0 ? loaded : undefined;
        },
        retry: false,
    });

    const files = useMemo<ImageFileItem[]>(
        () => (search.data?.pages ?? []).flatMap((page) => page.files),
        [search.data],
    );

    return {
        files,
        isLoading: search.isLoading,
        isError: search.isError,
        error: search.error,
        isFetchingNextPage: search.isFetchingNextPage,
        hasNextPage: search.hasNextPage,
        loadMore: search.fetchNextPage,
        retry: search.refetch,
    };
}
