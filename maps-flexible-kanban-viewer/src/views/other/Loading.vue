<template>
    <div id="h-m-load" v-if="showModal">
      <div class="content">
        <div class="loading"></div>
        {{content}}...
      </div>
    </div>
  </template>
  <script>
  export default {
    name: "h-loading",
    props: ["showModal", "content"]
  };
  </script>
  <style lang="scss">
  #h-m-load {
    position: fixed;
    top: 0;
    bottom: 0;
    left: 0;
    right: 0;
    background-color: rgba(55, 55, 55, 0.6);
    display: flex;
    align-items: center;
    justify-content: center;
    .content {
      font-size: 40px;
      padding: 20px 40px;
      color: #364a68;
      background-color: #ffffff;
      display: flex;
      align-items: center;
      justify-content: space-between;
      .loading {
        /* margin:100px auto; */
        width: 60px;
        height: 60px;
        border: 5px solid #333333;
        border-bottom: #aaa 5px solid;
        border-radius: 50%;
        margin: 0 20px 0 0 !important;
        animation: load 1.1s infinite linear;
        -webkit-animation: load 1.1s infinite linear;
        -moz-animation: load 1.1s infinite linear;
        -o-animation: load 1.1s infinite linear;
      }
      @keyframes load {
        from {
          transform: rotate(0deg);
          -ms-transform: rotate(0deg);
        }
        to {
          transform: rotate(360deg);
          -ms-transform: rotate(360deg);
        }
      }
      @-webkit-keyframes load {
        from {
          -webkit-transform: rotate(0deg);
        }
        to {
          -webkit-transform: rotate(360deg);
        }
      }
      @-moz-keyframes load {
        from {
          -moz-transform: rotate(0deg);
        }
        to {
          -moz-transform: rotate(360deg);
        }
      }
      @-o-keyframes load {
        from {
          -o-transform: rotate(0deg);
        }
        to {
          -o-transform: rotate(360deg);
        }
      }
    }
  }
  </style>