<template>
  <div class="table-skeleton-wrap">
    <el-skeleton
      animated
      :rows="rows"
    >
      <template #template>
        <div class="skeleton-header">
          <el-skeleton-item
            v-for="i in cols"
            :key="'h' + i"
            variant="text"
            class="skeleton-cell"
          />
        </div>
        <div
          v-for="r in rows"
          :key="'r' + r"
          class="skeleton-row"
          :class="{ 'even-row': r % 2 === 0 }"
        >
          <el-skeleton-item
            v-for="c in cols"
            :key="'c' + c"
            variant="text"
            class="skeleton-cell"
          />
        </div>
      </template>
    </el-skeleton>
  </div>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    rows?: number
    cols?: number
  }>(),
  {
    rows: 10,
    cols: 8,
  }
)
</script>

<style scoped lang="scss">
.table-skeleton-wrap {
  width: 100%;
  height: 100%;
  border: 1px solid #e6ebf2;
  border-top: none;
  background-color: #fff;
  display: flex;
  flex-direction: column;
  overflow: hidden;

  .skeleton-header {
    display: flex;
    background-color: #edf1f6;
    border-bottom: 1px solid #e6ebf2;
    padding: 12px 0;

    .skeleton-cell {
      height: 20px;
      margin: 0 16px;
      flex: 1;
    }
  }

  .skeleton-row {
    display: flex;
    border-bottom: 1px solid #e6ebf2;
    padding: 12px 0;

    &.even-row {
      background-color: #fcfcfd;
    }

    .skeleton-cell {
      height: 20px;
      margin: 0 16px;
      flex: 1;
    }
  }
}
</style>
